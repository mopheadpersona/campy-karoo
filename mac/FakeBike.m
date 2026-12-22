// Fake Bike: this Mac as a smart trainer and as a Campagnolo rear derailleur over Bluetooth LE, to
// try the virtual gears on a Karoo without the bike. Run through mac/fakebike.sh.
//
// Commands, one a line in the commands file:
//   trainer      show up as a trainer (FTMS)
//   levers       show up as the rear derailleur in its indoor mode (Zwift's controller protocol)
//   quiet        show up as nothing; a link that is up stays up
//   pedal <rpm>  turn the cranks, 0 stops; the power follows from what the trainer was told
//   press <bit>  one short press, by its bit in Zwift's map (ZwiftKeys.kt): 9 left paddle, 8 left
//                thumb, 13 right paddle, 12 right thumb, 6 left and 7 right Smart Button
//   quit
//
// Both parts go by one name (name=...), so give it one with the trainer's and the derailleur's
// name from the add-on's settings in it. What the Karoo writes is printed.

#import <CoreBluetooth/CoreBluetooth.h>
#import <Foundation/Foundation.h>
#include <math.h>

static NSString *const ZWIFT = @"0000000%d-19CA-4651-86E5-FA29DCDD09D1";

static void say(NSString *s) {
    static NSDateFormatter *f;
    if (!f) { f = [NSDateFormatter new]; f.dateFormat = @"HH:mm:ss.SSS"; }
    printf("%s  %s\n", [f stringFromDate:[NSDate date]].UTF8String, s.UTF8String);
    fflush(stdout);
}

static NSData *bytes(const uint8_t *b, NSUInteger n) { return [NSData dataWithBytes:b length:n]; }

@interface FakeBike : NSObject <CBPeripheralManagerDelegate>
@property(nonatomic, copy) NSString *name, *commands, *lastTold;
@property(nonatomic, strong) CBPeripheralManager *manager;
@property(nonatomic, strong) CBMutableCharacteristic *data, *control, *status, *async, *rx, *tx;
@property(nonatomic, strong) NSMutableArray<NSArray *> *outbox;      // @[characteristic, NSData]
@property(nonatomic) NSUInteger done, ticks;
@property(nonatomic) BOOL trainerHeard, leversHeard, rideOn;
@property(nonatomic) double rpm, grade, crr, cw, watts;              // watts < 0: simulation
@property(nonatomic) int pressed;
@property(nonatomic) CFAbsoluteTime pressedUntil;
@end

@implementation FakeBike

- (void)start {
    self.outbox = [NSMutableArray array];
    self.watts = -1; self.crr = 0.004; self.cw = 0.51; self.pressed = -1;
    self.manager = [[CBPeripheralManager alloc] initWithDelegate:self queue:nil];
    [NSTimer scheduledTimerWithTimeInterval:0.125 target:self selector:@selector(tick) userInfo:nil repeats:YES];
}

- (void)peripheralManagerDidUpdateState:(CBPeripheralManager *)m {
    if (m.state == CBManagerStateUnauthorized) { say(@"Bluetooth not allowed for Fake Bike"); return; }
    if (m.state != CBManagerStatePoweredOn) { say([NSString stringWithFormat:@"Bluetooth state %ld", (long)m.state]); return; }
    say(@"Bluetooth on");
    CBMutableCharacteristic *(^make)(NSString *, CBCharacteristicProperties, NSData *) = ^(NSString *u, CBCharacteristicProperties p, NSData *v) {
        CBAttributePermissions may = 0;
        if (p & CBCharacteristicPropertyRead) may |= CBAttributePermissionsReadable;
        if (p & (CBCharacteristicPropertyWrite | CBCharacteristicPropertyWriteWithoutResponse)) may |= CBAttributePermissionsWriteable;
        return [[CBMutableCharacteristic alloc] initWithType:[CBUUID UUIDWithString:u] properties:p value:v permissions:may];
    };
    const uint8_t feature[] = {0x86, 0x50, 0, 0, 0x0c, 0xe0, 0, 0}, range[] = {0, 0, 0xdc, 0x05, 1, 0};
    self.data = make(@"2AD2", CBCharacteristicPropertyNotify, nil);
    self.control = make(@"2AD9", CBCharacteristicPropertyWrite | CBCharacteristicPropertyIndicate, nil);
    self.status = make(@"2ADA", CBCharacteristicPropertyNotify, nil);
    self.async = make([NSString stringWithFormat:ZWIFT, 2], CBCharacteristicPropertyNotify, nil);
    self.rx = make([NSString stringWithFormat:ZWIFT, 3], CBCharacteristicPropertyWriteWithoutResponse | CBCharacteristicPropertyWrite, nil);
    self.tx = make([NSString stringWithFormat:ZWIFT, 4], CBCharacteristicPropertyIndicate, nil);
    CBMutableService *ftms = [[CBMutableService alloc] initWithType:[CBUUID UUIDWithString:@"1826"] primary:YES];
    ftms.characteristics = @[make(@"2ACC", CBCharacteristicPropertyRead, bytes(feature, 8)), self.data,
                             make(@"2AD8", CBCharacteristicPropertyRead, bytes(range, 6)), self.control, self.status];
    CBMutableService *zwift = [[CBMutableService alloc] initWithType:[CBUUID UUIDWithString:@"FC82"] primary:YES];
    zwift.characteristics = @[self.async, self.rx, self.tx];
    [m addService:ftms];
    [m addService:zwift];
}

- (void)showUpAs:(NSString *)service {
    [self.manager stopAdvertising];
    if (service) [self.manager startAdvertising:@{CBAdvertisementDataLocalNameKey: self.name,
                                                  CBAdvertisementDataServiceUUIDsKey: @[[CBUUID UUIDWithString:service]]}];
}

- (void)peripheralManagerDidStartAdvertising:(CBPeripheralManager *)m error:(NSError *)e {
    if (e) say([@"advertising failed: " stringByAppendingString:e.localizedDescription]);
}

- (void)peripheralManager:(CBPeripheralManager *)m central:(CBCentral *)c didSubscribeToCharacteristic:(CBCharacteristic *)ch {
    if (ch == self.data) { self.trainerHeard = YES; say(@"TRAINER connected"); }
    if (ch == self.async) { self.leversHeard = YES; say(@"LEVERS connected"); }
}

- (void)peripheralManager:(CBPeripheralManager *)m central:(CBCentral *)c didUnsubscribeFromCharacteristic:(CBCharacteristic *)ch {
    if (ch == self.data) { self.trainerHeard = NO; say(@"TRAINER let go"); }
    if (ch == self.async) { self.leversHeard = NO; self.rideOn = NO; say(@"LEVERS let go: a real derailleur shifts again now"); }
}

- (void)peripheralManager:(CBPeripheralManager *)m didReceiveWriteRequests:(NSArray<CBATTRequest *> *)requests {
    for (CBATTRequest *r in requests) {
        const uint8_t *b = r.value.bytes;
        NSUInteger n = r.value.length;
        if (n && [r.characteristic.UUID isEqual:self.control.UUID]) {
            NSString *told = [NSString stringWithFormat:@"op %02x", b[0]];
            if (b[0] == 0x05 && n >= 3) { self.watts = b[1] | b[2] << 8; told = [NSString stringWithFormat:@"ERG %.0f W", self.watts]; }
            if (b[0] == 0x11 && n >= 7) {
                self.watts = -1;
                self.grade = (int16_t)(b[3] | b[4] << 8) / 100.0; self.crr = b[5] / 10000.0; self.cw = b[6] / 100.0;
                told = [NSString stringWithFormat:@"SIM grade %.2f %%, cw %.2f", self.grade, self.cw];
            }
            if (![told isEqual:self.lastTold]) say([NSString stringWithFormat:@"told: %@ -> %.0f W at %.0f rpm", told, self.power, self.rpm]);
            self.lastTold = told;
            const uint8_t ok[] = {0x80, b[0], 0x01};
            [self send:bytes(ok, 3) to:self.control];
        }
        if ([r.characteristic.UUID isEqual:self.rx.UUID]) {
            say([NSString stringWithFormat:@"levers told: %@", [[NSString alloc] initWithData:r.value encoding:NSASCIIStringEncoding]]);
            const uint8_t yes[] = {'R', 'i', 'd', 'e', 'O', 'n', 0x02, 0x03};
            if (n >= 6 && !memcmp(b, yes, 6)) { self.rideOn = YES; [self send:bytes(yes, 8) to:self.tx]; }
        }
    }
    [m respondToRequest:requests.firstObject withResult:CBATTErrorSuccess];
}

- (void)send:(NSData *)d to:(CBMutableCharacteristic *)ch { [self.outbox addObject:@[ch, d]]; [self post]; }

- (void)post {
    while (self.outbox.count) {
        NSArray *o = self.outbox.firstObject;
        if (![self.manager updateValue:o[1] forCharacteristic:o[0] onSubscribedCentrals:nil]) return;
        [self.outbox removeObjectAtIndex:0];
    }
}

- (void)peripheralManagerIsReadyToUpdateSubscribers:(CBPeripheralManager *)m { [self post]; }

/** m/s on the real gear, 48 teeth on the Zwift Cog's 14. */
- (double)speed { return self.rpm / 60 * 48 / 14 * 2.1; }

- (double)power {
    if (self.rpm <= 0) return 0;
    if (self.watts >= 0) return self.watts;
    double a = atan(self.grade / 100), v = self.speed;
    return fmax(0, (83 * 9.81 * (sin(a) + self.crr * cos(a)) + 0.5 * self.cw * v * v) * v);
}

- (void)tick {
    [self obey];
    if (self.rideOn && self.leversHeard && self.outbox.count < 4) {
        uint32_t map = 0xffffffff;
        if (self.pressed >= 0 && CFAbsoluteTimeGetCurrent() < self.pressedUntil) map &= ~(1u << self.pressed);
        uint8_t m[8] = {0x23, 0x08};
        int n = 2;
        while (map >= 0x80) { m[n++] = 0x80 | (map & 0x7f); map >>= 7; }
        m[n++] = map;
        [self send:bytes(m, n) to:self.async];
    }
    if (++self.ticks % 2 == 0 && self.trainerHeard && self.outbox.count < 4) {
        int v = (int)(self.speed * 360), c = (int)(self.rpm * 2), p = (int)self.power;
        const uint8_t d[] = {0x44, 0, v & 0xff, v >> 8, c & 0xff, c >> 8, p & 0xff, p >> 8};
        [self send:bytes(d, 8) to:self.data];
    }
}

/** Does what was added to the commands file since the last look. */
- (void)obey {
    NSString *all = [NSString stringWithContentsOfFile:self.commands encoding:NSUTF8StringEncoding error:nil];
    NSArray<NSString *> *lines = [all componentsSeparatedByString:@"\n"];
    while (self.manager.state == CBManagerStatePoweredOn && self.done + 1 < lines.count) {
        NSArray<NSString *> *w = [lines[self.done++] componentsSeparatedByString:@" "];
        double value = w.count > 1 ? w[1].doubleValue : 0;
        say([@"> " stringByAppendingString:[w componentsJoinedByString:@" "]]);
        if ([w[0] isEqual:@"trainer"]) [self showUpAs:@"1826"];
        if ([w[0] isEqual:@"levers"]) [self showUpAs:@"0480"];
        if ([w[0] isEqual:@"quiet"]) [self showUpAs:nil];
        if ([w[0] isEqual:@"pedal"]) self.rpm = value;
        if ([w[0] isEqual:@"press"]) { self.pressed = (int)value; self.pressedUntil = CFAbsoluteTimeGetCurrent() + 0.3; }
        if ([w[0] isEqual:@"quit"]) exit(0);
    }
}

@end

int main(int argc, const char *argv[]) {
    @autoreleasepool {
        FakeBike *bike = [FakeBike new];
        for (int i = 1; i < argc; i++) {
            NSString *a = @(argv[i]);
            if ([a hasPrefix:@"log="]) freopen([a substringFromIndex:4].UTF8String, "a", stdout);
            if ([a hasPrefix:@"commands="]) bike.commands = [a substringFromIndex:9];
            if ([a hasPrefix:@"name="]) bike.name = [a substringFromIndex:5];
        }
        [bike start];
        [[NSRunLoop mainRunLoop] run];
    }
    return 0;
}
