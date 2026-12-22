// A very small adb for the browser: enough to install one app on a Karoo and run a few commands
// over USB (WebUSB: Chrome and Edge, also on Android). No library. The protocol is Android's own,
// packages/modules/adb/protocol.txt; test/adb.test.mjs tries this file against a pretend Karoo.

const CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f, OKAY = 0x59414b4f, CLSE = 0x45534c43, WRTE = 0x45545257;
const TOKEN = 1, SIGNATURE = 2, PUBLIC_KEY = 3;
const VERSION = 0x01000001, MAX_DATA = 256 * 1024;
const NOTHING = new Uint8Array(0);
const encode = s => new TextEncoder().encode(s);
const decode = b => new TextDecoder().decode(b);

/** The 24 bytes before every message. */
export function pack(command, arg0, arg1, data = NOTHING) {
    const v = new DataView(new ArrayBuffer(24));
    let sum = 0;
    for (const b of data) sum += b;
    [command, arg0, arg1, data.length, sum, command ^ 0xffffffff].forEach((x, i) => v.setUint32(i * 4, x >>> 0, true));
    return new Uint8Array(v.buffer);
}

export function unpack(bytes) {
    const v = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    const [command, arg0, arg1, length, , magic] = [0, 4, 8, 12, 16, 20].map(i => v.getUint32(i, true));
    return magic === (command ^ 0xffffffff) >>> 0 ? { command, arg0, arg1, length } : null;
}

// --- The key the Karoo asks about once ("Allow USB debugging?") --------------------------------

const hex = bytes => Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('');
const unhex = (s, size) => Uint8Array.from(s.padStart(size * 2, '0').match(/../g), x => parseInt(x, 16));
const big = s => BigInt('0x' + s);

function power(base, exponent, mod) {
    let result = 1n;
    for (let b = base % mod, e = exponent; e > 0n; e >>= 1n, b = b * b % mod) if (e & 1n) result = result * b % mod;
    return result;
}

/** A new RSA key as { n, d } in hex. It stays in this browser. */
export async function makeKey() {
    const pair = await crypto.subtle.generateKey(
        { name: 'RSASSA-PKCS1-v1_5', modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: 'SHA-1' }, true, ['sign', 'verify']);
    const jwk = await crypto.subtle.exportKey('jwk', pair.privateKey);
    const plain = s => hex(Uint8Array.from(atob(s.replace(/-/g, '+').replace(/_/g, '/')), c => c.charCodeAt(0)));
    return { n: plain(jwk.n), d: plain(jwk.d) };
}

/** adb signs the Karoo's 20 random bytes as if they were a SHA-1 already, which WebCrypto can't. */
export function sign(key, token) {
    const tail = '00' + '3021300906052b0e03021a05000414' + hex(token);
    const padded = '0001' + 'ff'.repeat(254 - tail.length / 2) + tail;
    return unhex(power(big(padded), big(key.d), big(key.n)).toString(16), 256);
}

/** The public key the way Android wants it: lengths and numbers for its own arithmetic, little end first. */
export function publicKey(key, name) {
    const n = big(key.n), word = 1n << 32n;
    let inverse = 1n;
    for (let i = 0; i < 6; i++) inverse = BigInt.asUintN(32, inverse * (2n - n * inverse));
    const out = new Uint8Array(524), v = new DataView(out.buffer);
    v.setUint32(0, 64, true);
    v.setUint32(4, Number((word - inverse) % word), true);
    out.set(unhex(n.toString(16), 256).reverse(), 8);
    out.set(unhex(((1n << 4096n) % n).toString(16), 256).reverse(), 264);
    v.setUint32(520, 65537, true);
    return btoa(String.fromCharCode(...out)) + ' ' + name;
}

// --- Talking to the Karoo -----------------------------------------------------------------------

export class Adb {
    /** [pipe]: write(bytes) and read() -> { command, arg0, arg1, data }. */
    constructor(pipe) { this.pipe = pipe; this.max = 4096; this.lastId = 0; }

    async send(command, arg0, arg1, data = NOTHING) {
        await this.pipe.write(pack(command, arg0, arg1, data));
        if (data.length) await this.pipe.write(data);
    }

    /** Says hello. [onAsk] is called when the Karoo shows its question and somebody has to tap Allow. */
    async connect(key, name, onAsk = () => {}) {
        await this.send(CNXN, VERSION, MAX_DATA, encode('host::features=cmd\0'));
        for (let signed = false; ;) {
            const m = await this.pipe.read();
            if (m.command === CNXN) { this.max = Math.min(m.arg1, MAX_DATA); return decode(m.data); }
            if (m.command !== AUTH || m.arg0 !== TOKEN) continue;      // left over from somebody else's talk
            if (!signed) { signed = true; await this.send(AUTH, SIGNATURE, 0, sign(key, m.data)); }
            else { onAsk(); await this.send(AUTH, PUBLIC_KEY, 0, encode(publicKey(key, name) + '\0')); }
        }
    }

    /** Runs a service ("shell:ls", "exec:...") to its end, feeds it [input], returns what it said. */
    async run(service, input = NOTHING, onPart = () => {}) {
        const id = ++this.lastId;
        let opened = false, sent = 0, said = '';
        await this.send(OPEN, id, 0, encode(service + '\0'));
        for (; ;) {
            const m = await this.pipe.read();
            if (m.arg1 !== id) continue;                               // an earlier command, already done with
            if (m.command === OKAY) {
                opened = true;
                if (sent < input.length) {
                    const part = input.subarray(sent, sent + this.max);
                    sent += part.length;
                    await this.send(WRTE, id, m.arg0, part);
                    onPart(sent / input.length);
                }
            } else if (m.command === WRTE) {
                said += decode(m.data);
                await this.send(OKAY, id, m.arg0);
            } else if (m.command === CLSE) {
                if (!opened) throw new Error('The Karoo refused: ' + service.split(' ')[0]);
                await this.send(CLSE, id, m.arg0);
                return said.trim();
            }
        }
    }

    shell(command) { return this.run('shell:' + command); }

    async install(apk, onPart) {
        const said = await this.run(`exec:cmd package install -r -S ${apk.length}`, apk, onPart);
        if (!said.includes('Success')) throw new Error('Not installed: ' + (said || 'no answer'));
    }
}

/** The USB cable. */
export class UsbPipe {
    static ADB = { classCode: 0xff, subclassCode: 0x42, protocolCode: 0x01 };

    /** Lets the rider pick the Karoo; has to be called from a click. */
    static choose() { return navigator.usb.requestDevice({ filters: [UsbPipe.ADB] }); }

    static async open(device) {
        const fits = a => a.interfaceClass === 0xff && a.interfaceSubclass === 0x42 && a.interfaceProtocol === 0x01;
        await device.open();
        for (const c of device.configurations) for (const i of c.interfaces) for (const a of i.alternates) {
            if (!fits(a)) continue;
            if (device.configuration?.configurationValue !== c.configurationValue) await device.selectConfiguration(c.configurationValue);
            await device.claimInterface(i.interfaceNumber);
            if (a.alternateSetting !== 0) await device.selectAlternateInterface(i.interfaceNumber, a.alternateSetting);
            const end = direction => a.endpoints.find(e => e.direction === direction && e.type === 'bulk');
            return Object.assign(new UsbPipe(), { device, in: end('in'), out: end('out') });
        }
        throw new Error('USB debugging is off on this Karoo');
    }

    async write(bytes) {
        const { device, out } = this;
        const r = await device.transferOut(out.endpointNumber, bytes);
        if (r.status !== 'ok') throw new Error('USB: ' + r.status);
        // A message that fills its last packet needs an empty one after it, or the Karoo waits for more.
        if (bytes.length % out.packetSize === 0) await device.transferOut(out.endpointNumber, NOTHING);
    }

    async read() {
        const { device, in: end } = this;
        for (; ;) {
            const r = await device.transferIn(end.endpointNumber, end.packetSize);
            if (r.status === 'stall') { await device.clearHalt('in', end.endpointNumber); continue; }
            if (r.data?.byteLength !== 24) continue;                   // an empty packet, or the rest of an old message
            const m = unpack(new Uint8Array(r.data.buffer, r.data.byteOffset, 24));
            if (!m) continue;
            m.data = new Uint8Array(m.length);
            for (let have = 0; have < m.length;) {
                const more = await device.transferIn(end.endpointNumber, m.length - have);
                m.data.set(new Uint8Array(more.data.buffer, more.data.byteOffset, more.data.byteLength), have);
                have += more.data.byteLength;
            }
            return m;
        }
    }

    async close() { try { await this.device.close(); } catch { /* unplugged */ } }
}
