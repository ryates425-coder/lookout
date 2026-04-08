import Foundation

enum NetInfo {
    /// IPv4 bound to a specific interface (e.g. `pdp_ip0`, `en0`) from `NWPath.availableInterfaces`.
    static func ipv4ForInterface(named ifName: String) -> String? {
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let first = ifaddr else { return nil }
        defer { freeifaddrs(ifaddr) }
        var ptr: UnsafeMutablePointer<ifaddrs>? = first
        while let p = ptr {
            ptr = p.pointee.ifa_next
            let iface = p.pointee
            guard let rawName = iface.ifa_name else { continue }
            let name = String(cString: rawName)
            guard name == ifName else { continue }
            if iface.ifa_addr.pointee.sa_family != UInt8(AF_INET) { continue }
            let fl = Int32(iface.ifa_flags)
            if (fl & IFF_LOOPBACK) != 0 { continue }
            let s = iface.ifa_addr.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { sin -> String? in
                var buf = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
                var adr = sin.pointee.sin_addr
                guard inet_ntop(AF_INET, &adr, &buf, socklen_t(INET_ADDRSTRLEN)) != nil else { return nil }
                let str = String(cString: buf)
                return str == "127.0.0.1" ? nil : str
            }
            if let s { return s }
        }
        return nil
    }

    static func primaryIPv4() -> String {
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let first = ifaddr else { return "?" }
        defer { freeifaddrs(ifaddr) }
        var ptr: UnsafeMutablePointer<ifaddrs>? = first
        while let p = ptr {
            ptr = p.pointee.ifa_next
            let iface = p.pointee
            if iface.ifa_addr.pointee.sa_family != UInt8(AF_INET) { continue }
            let fl = Int32(iface.ifa_flags)
            if (fl & IFF_LOOPBACK) != 0 { continue }
            let s = iface.ifa_addr.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { sin -> String? in
                var buf = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
                var adr = sin.pointee.sin_addr
                guard inet_ntop(AF_INET, &adr, &buf, socklen_t(INET_ADDRSTRLEN)) != nil else { return nil }
                let str = String(cString: buf)
                return str == "127.0.0.1" ? nil : str
            }
            if let s { return s }
        }
        return "?"
    }
}
