// docs/explain.js with Chrome's own words for what can go wrong:   node --test test/explain.test.mjs
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { explain, systemOf } from '../docs/explain.js';

const SYSTEMS = ['windows', 'linux', 'mac', 'android', ''];
const closedList = new DOMException('No device selected.', 'NotFoundError');
const pulledCable = new DOMException('The device was disconnected.', 'NotFoundError');
const accessDenied = new DOMException('Access denied.', 'SecurityError');
const notClaimed = new DOMException('Unable to claim interface.', 'NetworkError');
const transferError = new DOMException('A transfer error has occurred.', 'NetworkError');

test('a closed list: an empty one means that USB debugging is off, and step 1 is the way out', () => {
    for (const system of SYSTEMS) {
        const { text, link } = explain(closedList, system);
        assert.match(text, /^No Karoo chosen\./);
        assert.match(text, /list empty\? Then USB debugging is off/);
        assert.match(text, /step 1 above/);
        assert.equal(link, undefined);
    }
});

test('a pulled cable is no closed list, though Chrome gives both the same name', () => {
    assert.equal(pulledCable.name, closedList.name);
    for (const system of SYSTEMS) assert.match(explain(pulledCable, system).text, /broke off\. Check the cable/);
    // the same, thrown at once and not by a promise
    assert.match(explain(new DOMException("Failed to execute 'transferIn' on 'USBDevice': The device was disconnected.", 'NotFoundError')).text, /broke off/);
});

test('"A transfer error has occurred." is the cable as well', () => {
    for (const system of SYSTEMS) assert.equal(explain(transferError, system).text, explain(pulledCable, system).text);
});

for (const [name, error] of [['"Access denied."', accessDenied], ['"Unable to claim interface."', notClaimed]]) {
    test(`${name}: first close adb, then what this system may lack`, () => {
        const on = Object.fromEntries(SYSTEMS.map(s => [s, explain(error, s)]));
        for (const s of ['windows', 'linux', 'mac', '']) assert.match(on[s].text, /adb or Android Studio is open on this computer, close it/);
        assert.match(on.windows.text, /close it .*Windows may need a driver, see$/);
        assert.match(on.linux.text, /close it .*Linux may need a udev rule, see$/);
        for (const s of ['windows', 'linux']) assert.equal(on[s].link.text, 'Windows and Linux');
        for (const s of ['mac', 'android', '']) assert.equal(on[s].link, undefined);
        assert.doesNotMatch(on.mac.text, /driver|udev/);
        assert.doesNotMatch(on.android.text, /adb|computer/);
    });
}

test('the link leads to a heading that the README has', () => {
    const { href, text } = explain(accessDenied, 'windows').link;
    const heading = readFileSync(new URL('../README.md', import.meta.url), 'utf8').match(/^#+ (Windows and Linux)$/m)?.[1];
    assert.equal(heading, text);
    assert.equal(new URL(href).hash, '#' + heading.toLowerCase().replaceAll(' ', '-'));
});

test('what the Karoo itself says goes through as it is', () => {
    assert.deepEqual(explain(new Error('Not installed: Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]'), 'windows'),
        { text: 'Not installed: Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]' });
});

test('which system this is, from what each browser says of itself', () => {
    const agent = (userAgent, maxTouchPoints = 0) => systemOf({ userAgent, maxTouchPoints });
    assert.equal(systemOf({ userAgentData: { platform: 'Windows' }, userAgent: 'x' }), 'windows');
    assert.equal(systemOf({ userAgentData: { platform: 'Linux' }, userAgent: 'x' }), 'linux');
    assert.equal(systemOf({ userAgentData: { platform: 'macOS' }, userAgent: 'x' }), 'mac');
    assert.equal(systemOf({ userAgentData: { platform: 'Android' }, userAgent: 'x' }), 'android');
    assert.equal(systemOf({ userAgentData: { platform: 'Chrome OS' }, userAgent: 'Mozilla/5.0 (X11; CrOS x86_64 14541.0.0)' }), '');
    assert.equal(agent('Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0'), 'windows');
    assert.equal(agent('Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0'), 'linux');
    assert.equal(agent('Mozilla/5.0 (Android 15; Mobile; rv:140.0) Gecko/140.0 Firefox/140.0'), 'android');
    assert.equal(agent('Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36'), 'android');
    assert.equal(agent('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15'), 'mac');
    assert.equal(agent('Mozilla/5.0 (iPhone; CPU iPhone OS 18_7 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Mobile/15E148 Safari/604.1', 5), 'ios');
    assert.equal(agent('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15', 5), 'ios');     // an iPad
    assert.equal(systemOf({}), '');
});
