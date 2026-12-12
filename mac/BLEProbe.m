// BLE Probe: a small Bluetooth LE looker, used to find out what the groupset and the trainer send.
//
//   scan [seconds]                       list everything nearby: name, signal, services, maker data
//   probe <name or id> [seconds] [rideon] [write=<char uuid>:<hex>] ...
//                                        connect, list services and characteristics, read what can
//                                        be read, listen to everything that notifies, print it all
//
// "rideon" writes the bytes "RideOn" to Zwift's command characteristic, the first step every
// public description of the Zwift controller protocol starts with. Nothing is written without
// "rideon" or "write=". Run through mac/ble.sh, which starts this as its own small app so macOS
// asks once for Bluetooth and the output lands in mac/logs/.
//
// Objective-C, not Swift: this Mac's Swift tools and SDK don't match (10.12.2026), clang is fine.

#import <CoreBluetooth/CoreBluetooth.h>
#import <Foundation/Foundation.h>
#include <signal.h>

static NSDate *started;

static void say(NSString *s) {
    printf("%7.3f  %s\n", [[NSDate date] timeIntervalSinceDate:started], s.UTF8String);
    fflush(stdout);
}

static NSString *hexOf(NSData *d) {
    NSMutableArray *parts = [NSMutableArray array];
    const uint8_t *b = d.bytes;
    for (NSUInteger i = 0; i < d.length; i++) [parts addObject:[NSString stringWithFormat:@"%02x", b[i]]];
    return [parts componentsJoinedByString:@" "];
}

static NSString *asciiOf(NSData *d) {
    NSMutableString *s = [NSMutableString string];
    const uint8_t *b = d.bytes;
    for (NSUInteger i = 0; i < d.length; i++) [s appendFormat:@"%c", (b[i] >= 0x20 && b[i] <= 0x7e) ? b[i] : '.'];
    return s;
}

static NSData *bytesFromHex(NSString *s) {
    NSString *clean = [[s stringByReplacingOccurrencesOfString:@" " withString:@""] stringByReplacingOccurrencesOfString:@"0x" withString:@""];
    if (clean.length % 2) return nil;
    NSMutableData *out = [NSMutableData data];
    for (NSUInteger i = 0; i < clean.length; i += 2) {
        unsigned v = 0;
        NSScanner *sc = [NSScanner scannerWithString:[clean substringWithRange:NSMakeRange(i, 2)]];
        if (![sc scanHexInt:&v]) return nil;
        uint8_t b = (uint8_t)v;
        [out appendBytes:&b length:1];
    }
    return out;
}

static NSDictionary<NSString *, NSString *> *known(void) {
    static NSDictionary *k;
    if (!k) k = @{
        @"1826": @"Fitness Machine (FTMS)",
        @"2ACC": @"FTMS feature",
        @"2AD2": @"FTMS indoor bike data",
        @"2AD3": @"FTMS training status",
        @"2AD6": @"FTMS resistance range",
        @"2AD8": @"FTMS power range",
        @"2AD9": @"FTMS control point",
        @"2ADA": @"FTMS machine status",
        @"1818": @"Cycling Power",
        @"2A63": @"power measurement",
        @"1816": @"Cycling Speed and Cadence",
        @"180D": @"Heart Rate",
        @"180A": @"Device Information",
        @"2A29": @"maker name",
        @"2A24": @"model number",
        @"2A25": @"serial number",
        @"2A26": @"firmware",
        @"2A27": @"hardware",
        @"2A28": @"software",
        @"180F": @"Battery",
        @"2A19": @"battery level",
        @"FC82": @"Zwift (advertised by Zwift Ride / Click v2)",
        @"00000001-19CA-4651-86E5-FA29DCDD09D1": @"Zwift service",
        @"00000002-19CA-4651-86E5-FA29DCDD09D1": @"Zwift async (notify)",
        @"00000003-19CA-4651-86E5-FA29DCDD09D1": @"Zwift sync RX (we write)",
        @"00000004-19CA-4651-86E5-FA29DCDD09D1": @"Zwift sync TX (indicate)",
    };
    return k;
}

static NSString *label(CBUUID *u) {
    NSString *s = u.UUIDString.uppercaseString;
    NSString *n = known()[s];
    return n ? [NSString stringWithFormat:@"%@ %@", s, n] : s;
}

static BOOL isZwift(CBUUID *u) {
    NSString *s = u.UUIDString.uppercaseString;
    return [s containsString:@"19CA-4651-86E5-FA29DCDD09D1"] || [s isEqualToString:@"FC82"];
}

static BOOL readVarint(const uint8_t *b, NSUInteger len, NSUInteger *i, uint64_t *out) {
    uint64_t v = 0;
    int shift = 0;
    while (*i < len) {
        uint8_t c = b[(*i)++];
        v |= (uint64_t)(c & 0x7f) << shift;
        if (!(c & 0x80)) { *out = v; return YES; }
        shift += 7;
        if (shift > 63) return NO;
    }
    return NO;
}

static NSString *binary(uint64_t v) {
    if (v == 0) return @"0";
    NSMutableString *s = [NSMutableString string];
    while (v) { [s insertString:(v & 1) ? @"1" : @"0" atIndex:0]; v >>= 1; }
    return s;
}

/// A plain protobuf reader, so the Zwift messages (a type byte, then protobuf) print as fields.
static NSString *protobuf(NSData *d, int depth) {
    const uint8_t *b = d.bytes;
    NSUInteger len = d.length, i = 0;
    NSMutableArray *parts = [NSMutableArray array];
    while (i < len) {
        uint64_t key = 0;
        if (!readVarint(b, len, &i, &key) || key == 0) return nil;
        uint64_t field = key >> 3;
        switch (key & 7) {
        case 0: {
            uint64_t v = 0;
            if (!readVarint(b, len, &i, &v)) return nil;
            [parts addObject:[NSString stringWithFormat:@"%llu=%llu (0x%llx, bits %@)", field, v, v, binary(v)]];
            break;
        }
        case 2: {
            uint64_t n = 0;
            if (!readVarint(b, len, &i, &n) || i + n > len) return nil;
            NSData *sub = [d subdataWithRange:NSMakeRange(i, (NSUInteger)n)];
            i += n;
            NSString *inner = (depth < 3 && sub.length) ? protobuf(sub, depth + 1) : nil;
            [parts addObject:inner ? [NSString stringWithFormat:@"%llu={%@}", field, inner]
                                   : [NSString stringWithFormat:@"%llu=[%@]", field, hexOf(sub)]];
            break;
        }
        case 5:
            if (i + 4 > len) return nil;
            [parts addObject:[NSString stringWithFormat:@"%llu=f32[%@]", field, hexOf([d subdataWithRange:NSMakeRange(i, 4)])]];
            i += 4;
            break;
        case 1:
            if (i + 8 > len) return nil;
            [parts addObject:[NSString stringWithFormat:@"%llu=f64[%@]", field, hexOf([d subdataWithRange:NSMakeRange(i, 8)])]];
            i += 8;
            break;
        default:
            return nil;
        }
    }
    return [parts componentsJoinedByString:@" "];
}

static NSString *describe(NSData *d, BOOL zwift) {
    NSMutableString *s = [NSMutableString stringWithFormat:@"[%lu] %@  |%@|", (unsigned long)d.length, hexOf(d), asciiOf(d)];
    if (zwift && d.length) {
        NSString *p = protobuf([d subdataWithRange:NSMakeRange(1, d.length - 1)], 0);
        if (p) [s appendFormat:@"\n           type 0x%02x: %@", ((const uint8_t *)d.bytes)[0], p];
    }
    return s;
}

@interface Probe : NSObject <CBCentralManagerDelegate, CBPeripheralDelegate>
@property(nonatomic) BOOL scanOnly;
@property(nonatomic, copy) NSString *target;
@property(nonatomic) double seconds;
@property(nonatomic) BOOL rideOn;
@property(nonatomic, strong) NSArray<NSArray *> *writes; // @[CBUUID, NSData]
@property(nonatomic, strong) CBCentralManager *central;
@property(nonatomic, strong) CBPeripheral *peripheral;
@property(nonatomic, strong) NSMutableDictionary<NSUUID *, NSString *> *seen;
@property(nonatomic) NSInteger pendingServices;
@property(nonatomic) BOOL listed;
@end

@implementation Probe

- (void)start {
    self.seen = [NSMutableDictionary dictionary];
    self.central = [[CBCentralManager alloc] initWithDelegate:self queue:nil];
}

- (void)centralManagerDidUpdateState:(CBCentralManager *)c {
    switch (c.state) {
    case CBManagerStatePoweredOn:
        say(@"Bluetooth on, scanning");
        [c scanForPeripheralsWithServices:nil options:@{CBCentralManagerScanOptionAllowDuplicatesKey: @YES}];
        break;
    case CBManagerStateUnauthorized:
        say(@"Bluetooth not allowed for BLE Probe: System Settings > Privacy & Security > Bluetooth");
        exit(2);
    case CBManagerStatePoweredOff:
        say(@"Bluetooth is off on the Mac");
        exit(2);
    default:
        say([NSString stringWithFormat:@"Bluetooth state %ld", (long)c.state]);
    }
}

- (void)centralManager:(CBCentralManager *)c didDiscoverPeripheral:(CBPeripheral *)p
     advertisementData:(NSDictionary<NSString *, id> *)ad RSSI:(NSNumber *)rssi {
    NSString *name = p.name ?: ad[CBAdvertisementDataLocalNameKey] ?: @"(no name)";
    NSMutableString *line = [NSMutableString stringWithFormat:@"%@  id %@", name, p.identifier.UUIDString];
    NSArray<CBUUID *> *services = ad[CBAdvertisementDataServiceUUIDsKey];
    if (services.count) {
        NSMutableArray *names = [NSMutableArray array];
        for (CBUUID *u in services) [names addObject:label(u)];
        [line appendFormat:@"\n           services: %@", [names componentsJoinedByString:@", "]];
    }
    NSData *m = ad[CBAdvertisementDataManufacturerDataKey];
    if (m.length >= 2) {
        const uint8_t *b = m.bytes;
        [line appendFormat:@"\n           maker data: company 0x%04x, %@", b[0] | (b[1] << 8),
                           hexOf([m subdataWithRange:NSMakeRange(2, m.length - 2)])];
    }
    NSDictionary<CBUUID *, NSData *> *sd = ad[CBAdvertisementDataServiceDataKey];
    for (CBUUID *u in sd) [line appendFormat:@"\n           service data: %@ = %@", label(u), hexOf(sd[u])];
    NSNumber *conn = ad[CBAdvertisementDataIsConnectable];
    if (conn) [line appendFormat:@"\n           connectable: %@", conn.boolValue ? @"yes" : @"no"];
    if (![self.seen[p.identifier] isEqualToString:line]) {
        self.seen[p.identifier] = line;
        say([NSString stringWithFormat:@"%@ dBm  %@", rssi, line]);
    }
    if (!self.scanOnly && !self.peripheral) {
        NSString *t = self.target.lowercaseString;
        if ([name.lowercaseString containsString:t] || [p.identifier.UUIDString.lowercaseString isEqualToString:t]) {
            self.peripheral = p;
            [c stopScan];
            say([NSString stringWithFormat:@"CONNECTING to %@", name]);
            p.delegate = self;
            [c connectPeripheral:p options:nil];
        }
    }
}

- (void)centralManager:(CBCentralManager *)c didConnectPeripheral:(CBPeripheral *)p {
    say([NSString stringWithFormat:@"CONNECTED to %@ (from here on, watch the derailleur: does it still shift?)", p.name]);
    [p discoverServices:nil];
}

- (void)centralManager:(CBCentralManager *)c didFailToConnectPeripheral:(CBPeripheral *)p error:(NSError *)e {
    say([NSString stringWithFormat:@"connect failed: %@", e.localizedDescription]);
    exit(1);
}

- (void)centralManager:(CBCentralManager *)c didDisconnectPeripheral:(CBPeripheral *)p error:(NSError *)e {
    say([NSString stringWithFormat:@"DISCONNECTED from %@ %@", p.name, e ? e.localizedDescription : @""]);
}

- (void)peripheral:(CBPeripheral *)p didDiscoverServices:(NSError *)e {
    for (CBService *s in p.services) {
        say([NSString stringWithFormat:@"service %@", label(s.UUID)]);
        self.pendingServices++;
        [p discoverCharacteristics:nil forService:s];
    }
}

- (void)peripheral:(CBPeripheral *)p didDiscoverCharacteristicsForService:(CBService *)s error:(NSError *)e {
    for (CBCharacteristic *ch in s.characteristics) {
        NSMutableArray *props = [NSMutableArray array];
        CBCharacteristicProperties pr = ch.properties;
        if (pr & CBCharacteristicPropertyRead) [props addObject:@"read"];
        if (pr & CBCharacteristicPropertyWrite) [props addObject:@"write"];
        if (pr & CBCharacteristicPropertyWriteWithoutResponse) [props addObject:@"write-no-response"];
        if (pr & CBCharacteristicPropertyNotify) [props addObject:@"notify"];
        if (pr & CBCharacteristicPropertyIndicate) [props addObject:@"indicate"];
        say([NSString stringWithFormat:@"   char %@  in %@  [%@]", label(ch.UUID), label(s.UUID), [props componentsJoinedByString:@", "]]);
        if (pr & CBCharacteristicPropertyRead) [p readValueForCharacteristic:ch];
        if (pr & (CBCharacteristicPropertyNotify | CBCharacteristicPropertyIndicate)) [p setNotifyValue:YES forCharacteristic:ch];
    }
    if (--self.pendingServices == 0 && !self.listed) {
        self.listed = YES;
        // Give the subscriptions a moment, then do the writes asked for.
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, NSEC_PER_SEC), dispatch_get_main_queue(), ^{ [self doWrites:p]; });
    }
}

- (CBCharacteristic *)find:(CBPeripheral *)p uuid:(CBUUID *)u {
    for (CBService *s in p.services)
        for (CBCharacteristic *ch in s.characteristics)
            if ([ch.UUID isEqual:u]) return ch;
    return nil;
}

- (void)send:(CBPeripheral *)p char:(CBCharacteristic *)ch data:(NSData *)d {
    CBCharacteristicWriteType type = (ch.properties & CBCharacteristicPropertyWrite) ? CBCharacteristicWriteWithResponse : CBCharacteristicWriteWithoutResponse;
    say([NSString stringWithFormat:@"WRITE %@ <- %@  |%@|", label(ch.UUID), hexOf(d), asciiOf(d)]);
    [p writeValue:d forCharacteristic:ch type:type];
}

- (void)doWrites:(CBPeripheral *)p {
    if (self.rideOn) {
        CBCharacteristic *ch = [self find:p uuid:[CBUUID UUIDWithString:@"00000003-19CA-4651-86E5-FA29DCDD09D1"]];
        if (ch) [self send:p char:ch data:[@"RideOn" dataUsingEncoding:NSASCIIStringEncoding]];
        else say(@"no Zwift sync RX characteristic here, RideOn not sent");
    }
    for (NSArray *w in self.writes) {
        CBCharacteristic *ch = [self find:p uuid:w[0]];
        if (ch) [self send:p char:ch data:w[1]];
        else say([NSString stringWithFormat:@"no characteristic %@, not written", [w[0] UUIDString]]);
    }
    say([NSString stringWithFormat:@"listening until %.0f s: press the levers now, one at a time, and note which", self.seconds]);
}

- (void)peripheral:(CBPeripheral *)p didUpdateValueForCharacteristic:(CBCharacteristic *)ch error:(NSError *)e {
    if (e) { say([NSString stringWithFormat:@"value error %@: %@", label(ch.UUID), e.localizedDescription]); return; }
    if (!ch.value) return;
    say([NSString stringWithFormat:@"<- %@  %@", label(ch.UUID), describe(ch.value, isZwift(ch.UUID))]);
}

- (void)peripheral:(CBPeripheral *)p didWriteValueForCharacteristic:(CBCharacteristic *)ch error:(NSError *)e {
    say([NSString stringWithFormat:@"write %@: %@", label(ch.UUID), e ? [@"FAILED " stringByAppendingString:e.localizedDescription] : @"ok"]);
}

- (void)peripheral:(CBPeripheral *)p didUpdateNotificationStateForCharacteristic:(CBCharacteristic *)ch error:(NSError *)e {
    say([NSString stringWithFormat:@"listen %@: %@", label(ch.UUID),
                                   e ? [@"FAILED " stringByAppendingString:e.localizedDescription] : (ch.isNotifying ? @"on" : @"off")]);
}

- (void)finish {
    CBPeripheral *p = self.peripheral;
    if (p && (p.state == CBPeripheralStateConnected || p.state == CBPeripheralStateConnecting)) {
        say(@"time is up, disconnecting (from here on: does the derailleur shift again?)");
        [self.central cancelPeripheralConnection:p];
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, 1500 * NSEC_PER_MSEC), dispatch_get_main_queue(), ^{ exit(0); });
    } else {
        if (self.scanOnly) say([NSString stringWithFormat:@"done, %lu devices seen", (unsigned long)self.seen.count]);
        exit(0);
    }
}

@end

static void onTerm(int sig) { exit(0); }

int main(int argc, const char *argv[]) {
    @autoreleasepool {
        started = [NSDate date];
        // log=<path> first: write there (macOS's `open` refuses --stdout for this app, 11.12.2026).
        if (argc > 1 && strncmp(argv[1], "log=", 4) == 0) {
            freopen(argv[1] + 4, "a", stdout);
            freopen(argv[1] + 4, "a", stderr);
            argv++;
            argc--;
        }
        setvbuf(stdout, NULL, _IOLBF, 0);
        if (argc < 2) {
            printf("usage: scan [seconds] | probe <name or id> [seconds] [rideon] [write=<char uuid>:<hex>]\n");
            return 64;
        }
        NSString *command = @(argv[1]);
        if ([command isEqualToString:@"decode"] && argc == 3) {     // offline: decode one captured message
            NSData *d = bytesFromHex(@(argv[2]));
            printf("%s\n", d ? describe(d, YES).UTF8String : "bad hex");
            return d ? 0 : 64;
        }
        Probe *probe = [Probe new];
        probe.seconds = 20;
        NSMutableArray *writes = [NSMutableArray array];
        for (int i = 2; i < argc; i++) {
            NSString *a = @(argv[i]);
            if ([a isEqualToString:@"rideon"]) probe.rideOn = YES;
            else if ([a hasPrefix:@"write="]) {
                NSArray *spec = [[a substringFromIndex:6] componentsSeparatedByString:@":"];
                NSData *d = spec.count == 2 ? bytesFromHex(spec[1]) : nil;
                if (!d) { printf("bad write: %s\n", argv[i]); return 64; }
                [writes addObject:@[[CBUUID UUIDWithString:spec[0]], d]];
            } else if (a.doubleValue > 0 && [a rangeOfCharacterFromSet:[[NSCharacterSet characterSetWithCharactersInString:@"0123456789."] invertedSet]].location == NSNotFound) {
                probe.seconds = a.doubleValue;
            } else if (!probe.target) probe.target = a;
        }
        probe.writes = writes;
        if ([command isEqualToString:@"scan"]) probe.scanOnly = YES;
        else if ([command isEqualToString:@"probe"]) {
            if (!probe.target) { printf("probe needs a name or id\n"); return 64; }
        } else { printf("unknown command %s\n", argv[1]); return 64; }
        signal(SIGTERM, onTerm);
        [probe start];
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(probe.seconds * NSEC_PER_SEC)), dispatch_get_main_queue(), ^{ [probe finish]; });
        [[NSRunLoop mainRunLoop] run];
    }
    return 0;
}
