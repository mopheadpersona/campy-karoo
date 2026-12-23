// What the browser says when it can't get to the Karoo, in words a rider can use.
// Chrome's own words are in third_party/blink/renderer/modules/webusb (usb.cc, usb_device.cc);
// test/explain.test.mjs goes through them.

const MORE = { text: 'Windows and Linux', href: 'https://github.com/mopheadpersona/campy-karoo#windows-and-linux' };

/** 'windows', 'linux', 'mac', 'android' or 'ios' (iPads too, which call themselves Macs), or '' for the rest. */
export function systemOf({ userAgentData, userAgent = '', maxTouchPoints = 0 } = {}) {
    const says = userAgentData?.platform || userAgent;
    if (/android/i.test(says)) return 'android';
    if (/iphone|ipad|ipod|\bios\b/i.test(says) || (/mac/i.test(says) && maxTouchPoints > 1)) return 'ios';
    if (/windows/i.test(says)) return 'windows';
    if (/mac/i.test(says)) return 'mac';
    return /linux/i.test(says) ? 'linux' : '';
}

/** What to tell the rider: { text }, and for some a { link } to go behind it. */
export function explain(error, system = '') {
    const said = error.message ?? '';
    // Chrome gives a pulled cable and a closed list the same name, NotFoundError. So the cable comes first.
    if (/disconnected|transfer|device unavailable/i.test(said)) return { text: 'The connection to the Karoo broke off. Check the cable and try again.' };
    if (error.name === 'NotFoundError') return { text: 'No Karoo chosen. Was the list empty? Then USB debugging is off on the Karoo: do step 1 above. If it is on, try another cable, some only charge.' };
    if (/claim|access denied/i.test(said)) return kept(system);
    return { text: said };
}

/** "Access denied." and "Unable to claim interface.": something on this side keeps the browser away from the Karoo. */
function kept(system) {
    if (system === 'android') return { text: 'Android kept the browser away from the Karoo. Try again and tap OK when it asks.' };
    const close = "The browser can't get hold of the Karoo. If adb or Android Studio is open on this computer, close it (adb kill-server) and try again.";
    if (system === 'windows') return { text: `${close} Otherwise Windows may need a driver, see`, link: MORE };
    if (system === 'linux') return { text: `${close} Otherwise Linux may need a udev rule, see`, link: MORE };
    return { text: close };
}
