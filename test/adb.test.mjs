// docs/adb.js against a pretend Karoo:   node --test test/adb.test.mjs
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { createPrivateKey, createPublicKey, constants, publicDecrypt, randomBytes } from 'node:crypto';
import { existsSync, mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { Adb, makeKey, pack, publicKey, sign, unpack, UsbPipe } from '../docs/adb.js';

const C = { CNXN: 0x4e584e43, AUTH: 0x48545541, OPEN: 0x4e45504f, OKAY: 0x59414b4f, CLSE: 0x45534c43, WRTE: 0x45545257 };
const b64url = h => Buffer.from(h, 'hex').toString('base64url');
const nodeKey = key => createPublicKey({ key: { kty: 'RSA', n: b64url(key.n), e: 'AQAB' }, format: 'jwk' });

/** A Karoo at the other end of the cable, as WebUSB shows it: packets of 512 bytes, empty ones after full ones. */
class PretendKaroo {
    constructor({ knows = null, apps = {}, max = 256 * 1024 } = {}) {
        Object.assign(this, { knows, apps, max, queue: [], waiting: [], granted: [], ran: [], asked: 0, streams: new Map(), want: 24, got: [], opened: false, claimed: null });
        const alternate = { alternateSetting: 0, interfaceClass: 0xff, interfaceSubclass: 0x42, interfaceProtocol: 1,
            endpoints: [{ endpointNumber: 1, direction: 'out', type: 'bulk', packetSize: 512 }, { endpointNumber: 2, direction: 'in', type: 'bulk', packetSize: 512 }] };
        this.configuration = { configurationValue: 1 };
        this.configurations = [{ configurationValue: 1, interfaces: [
            { interfaceNumber: 0, alternates: [{ alternateSetting: 0, interfaceClass: 0xff, interfaceSubclass: 0xff, interfaceProtocol: 0x30, endpoints: [] }] },
            { interfaceNumber: 1, alternates: [alternate] }] }];
    }
    async open() { this.opened = true; }
    async close() { this.opened = false; }
    async claimInterface(n) { this.claimed = n; }

    async transferOut(endpoint, data) {
        assert.equal(endpoint, 1); assert.equal(this.claimed, 1);
        const bytes = new Uint8Array(data.buffer ? data.buffer.slice(data.byteOffset, data.byteOffset + data.byteLength) : data);
        if (this.needsEmpty) { assert.equal(bytes.length, 0, 'an empty packet has to follow a full one'); this.needsEmpty = false; return { status: 'ok' }; }
        assert.ok(bytes.length > 0, 'an empty packet nobody needs');
        this.needsEmpty = bytes.length % 512 === 0;
        if (!this.head) {
            assert.equal(bytes.length, 24);
            this.head = unpack(bytes); assert.ok(this.head, 'magic');
            this.sum = new DataView(bytes.buffer).getUint32(16, true);
            if (this.head.length) return { status: 'ok' };
            this.take(this.head, new Uint8Array(0));
        } else {
            assert.equal(bytes.length, this.head.length);
            assert.equal(bytes.reduce((a, b) => a + b, 0) >>> 0, this.sum, 'checksum');
            this.take(this.head, bytes);
        }
        this.head = null;
        return { status: 'ok' };
    }

    /** One transfer: ends with a short packet or when [length] bytes are there, like the real thing. */
    async transferIn(endpoint, length) {
        assert.equal(endpoint, 2);
        while (!this.queue.length) await new Promise(r => this.waiting.push(r));
        const first = this.queue[0];
        const part = first.subarray(0, length);
        assert.ok(length % 512 === 0 || length >= first.length || length === first.length, 'babble: asked for less than what comes');
        if (part.length === first.length) this.queue.shift(); else this.queue[0] = first.subarray(length);
        return { status: 'ok', data: new DataView(part.buffer, part.byteOffset, part.byteLength) };
    }

    say(command, arg0, arg1, data = new Uint8Array(0)) {
        this.queue.push(pack(command, arg0, arg1, data));
        if (data.length) { this.queue.push(Uint8Array.from(data)); if (data.length % 512 === 0) this.queue.push(new Uint8Array(0)); }
        this.waiting.splice(0).forEach(r => r());
    }

    ask() { this.token = randomBytes(20); this.say(C.AUTH, 1, 0, this.token); }
    welcome() { this.say(C.CNXN, 0x01000001, this.max, Buffer.from('device::ro.product.model=k24;features=cmd,shell_v2')); }

    take(m, data) {
        const text = Buffer.from(data).toString().replace(/\0$/, '');
        if (m.command === C.CNXN) { assert.match(text, /^host::/); this.ask(); }
        else if (m.command === C.AUTH && m.arg0 === 2) {
            const known = this.knows && publicDecrypt({ key: this.knows, padding: constants.RSA_PKCS1_PADDING }, data);
            if (known && known.equals(Buffer.concat([Buffer.from('3021300906052b0e03021a05000414', 'hex'), this.token]))) this.welcome(); else this.ask();
        } else if (m.command === C.AUTH && m.arg0 === 3) { this.asked++; this.offered = text; setTimeout(() => this.welcome(), 20); }
        else if (m.command === C.OPEN) this.open_(m.arg0, text);
        else if (m.command === C.WRTE) {
            const s = this.streams.get(m.arg0);
            assert.ok(data.length <= this.max);
            s.got.push(data); s.have += data.length;
            this.say(C.OKAY, s.id, m.arg0);
            if (s.have >= s.want) { this.installed = Buffer.concat(s.got); this.apps[s.app] = true; this.end(m.arg0, s.id, 'Success\n'); }
        }
    }

    open_(remote, service) {
        this.ran.push(service);
        const id = 100 + this.ran.length;
        const install = service.match(/^exec:cmd package install -r -S (\d+)$/);
        if (service.startsWith('nonsense:')) { this.say(C.CLSE, 0, remote); return; }
        this.say(C.OKAY, id, remote);
        if (install) { this.streams.set(remote, { id, want: +install[1], have: 0, got: [], app: 'campy' }); return; }
        const grant = service.match(/pm grant (\S+) (\S+)/);
        if (grant) this.granted.push(grant[2]);
        this.end(remote, id, service.includes('long') ? 'x'.repeat(1024) + '\n' : service.includes('echo') ? service.split('echo ')[1] + '\n' : '');
    }
    end(remote, id, text) { if (text) this.say(C.WRTE, id, remote, Buffer.from(text)); this.say(C.CLSE, id, remote); }
}

const key = await makeKey();

test('the signature is the one Android checks', () => {
    const token = randomBytes(20);
    const back = publicDecrypt({ key: nodeKey(key), padding: constants.RSA_PKCS1_PADDING }, sign(key, token));
    assert.equal(back.toString('hex'), '3021300906052b0e03021a05000414' + token.toString('hex'));
});

test('the public key is written as adb itself writes it', { skip: !process.env.ADB || !existsSync(process.env.ADB) }, () => {
    const dir = mkdtempSync(join(tmpdir(), 'campy-key-'));
    try {
        execFileSync(process.env.ADB, ['keygen', join(dir, 'k')], { stdio: 'ignore' });
        const jwk = createPrivateKey(readFileSync(join(dir, 'k'))).export({ format: 'jwk' });
        const same = { n: Buffer.from(jwk.n, 'base64url').toString('hex'), d: Buffer.from(jwk.d, 'base64url').toString('hex') };
        const theirs = readFileSync(join(dir, 'k.pub'), 'utf8').trim().split(' ')[0];
        assert.equal(publicKey(same, 'x').split(' ')[0], theirs);
    } finally { rmSync(dir, { recursive: true }); }
});

test('a new browser: the Karoo asks once, then installs and grants', async () => {
    const karoo = new PretendKaroo();
    const adb = new Adb(await UsbPipe.open(karoo));
    let asked = 0;
    assert.match(await adb.connect(key, 'campy-karoo@browser', () => asked++), /model=k24/);
    assert.equal(asked, 1); assert.equal(karoo.asked, 1);
    assert.match(karoo.offered, /^[A-Za-z0-9+/]{699}= campy-karoo@browser$/);
    const apk = randomBytes(256 * 1024 * 3 + 777), parts = [];
    await adb.install(apk, p => parts.push(p));
    assert.ok(karoo.installed.equals(apk)); assert.equal(parts.length, 4); assert.equal(parts.at(-1), 1);
    await adb.shell('pm grant local.karoo.campy android.permission.READ_LOGS');
    await adb.shell('pm grant local.karoo.campy android.permission.WRITE_SECURE_SETTINGS');
    assert.deepEqual(karoo.granted, ['android.permission.READ_LOGS', 'android.permission.WRITE_SECURE_SETTINGS']);
    assert.equal(await adb.shell('echo hello'), 'hello');
});

test('a browser the Karoo knows is let in without a question', async () => {
    const karoo = new PretendKaroo({ knows: nodeKey(key) });
    const adb = new Adb(await UsbPipe.open(karoo));
    await adb.connect(key, 'x', () => assert.fail('asked again'));
    assert.equal(karoo.asked, 0);
});

test('full packets, small Karoos and an app that is a whole number of packets', async () => {
    const karoo = new PretendKaroo({ knows: nodeKey(key), max: 4096 });
    const adb = new Adb(await UsbPipe.open(karoo));
    await adb.connect(key, 'x');
    const apk = randomBytes(4096 * 5);
    await adb.install(apk);
    assert.ok(karoo.installed.equals(apk));
    assert.equal((await adb.shell('long')).length, 1024);        // an answer of exactly two packets, an empty one after it
    assert.equal(await adb.shell('echo still there'), 'still there');
});

test('what the Karoo refuses is an error, and the next command still works', async () => {
    const adb = new Adb(await UsbPipe.open(new PretendKaroo({ knows: nodeKey(key) })));
    await adb.connect(key, 'x');
    await assert.rejects(adb.run('nonsense:'), /refused/);
    assert.equal(await adb.shell('echo ok'), 'ok');
});
