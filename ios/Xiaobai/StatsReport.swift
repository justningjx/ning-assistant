import Foundation
import Network
import CryptoKit

/// 匿名报到（主人定版：无开关、无按钮）。
/// 首次启动自动报到一次：UserDefaults 持久保存随机匿名机器标识，
/// 发出的是其哈希；报到成功后记账（stats_reported），同一机器只报到
/// 一次（失败下次启动再试，直到成功一次）。内容与安卓一致：主题
/// xiaobai/v1/stats-heartbeat，JSON 只有 id_hash+os+ver+ts，另以保留
/// 消息发子主题 xiaobai/v1/stats-heartbeat/<id_hash>。极简 MQTT 3.1.1 QoS0。
/// 注意：本文件为源码同步，尚未在 Xcode 编译验证（无 Mac 环境）。
enum StatsReport {
    private static let hosts = ["broker.emqx.io", "test.mosquitto.org", "broker.hivemq.com"]
    private static let queue = DispatchQueue(label: "xiaobai.stats-report")

    static func reportOnceIfNeeded() {
        let defaults = UserDefaults.standard
        if defaults.bool(forKey: "stats_reported") { return }
        var anonId = defaults.string(forKey: "stats_anon_id") ?? ""
        if anonId.isEmpty {
            anonId = UUID().uuidString
            defaults.set(anonId, forKey: "stats_anon_id")
        }
        let digest = SHA256.hash(data: Data("xiaobai-stats-v1|\(anonId)".utf8))
        let idHash = digest.prefix(16).map { String(format: "%02x", $0) }.joined()
        let ver = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.7.51"
        let ts = Int64(Date().timeIntervalSince1970 * 1000)
        let payload = "{\"id_hash\":\"\(idHash)\",\"os\":\"ios\",\"ver\":\"\(ver)\",\"ts\":\(ts)}"
        tryHost(index: 0, idHash: idHash, payload: payload)
    }

    private static func tryHost(index: Int, idHash: String, payload: String) {
        guard index < hosts.count else { return }
        let conn = NWConnection(host: NWEndpoint.Host(hosts[index]),
                                port: 1883, using: .tcp)
        var finished = false
        func fail() {
            if finished { return }
            finished = true
            conn.cancel()
            tryHost(index: index + 1, idHash: idHash, payload: payload)
        }
        queue.asyncAfter(deadline: .now() + 10) { fail() }
        conn.stateUpdateHandler = { state in
            switch state {
            case .ready:
                conn.send(content: connectPacket(clientId: "xiaobai-ios-\(idHash.prefix(8))"),
                          completion: .contentProcessed { error in
                    if error != nil { fail(); return }
                    conn.receive(minimumIncompleteLength: 4, maximumLength: 4) { data, _, _, error in
                        guard error == nil, let data, data.count == 4,
                              data[0] == 0x20, data[3] == 0 else { fail(); return }
                        var packets = publishPacket(topic: "xiaobai/v1/stats-heartbeat",
                                                    payload: payload, retained: false)
                        packets.append(publishPacket(
                            topic: "xiaobai/v1/stats-heartbeat/\(idHash)",
                            payload: payload, retained: true))
                        packets.append(Data([0xE0, 0x00])) // DISCONNECT
                        conn.send(content: packets, completion: .contentProcessed { error in
                            if error != nil { fail(); return }
                            if finished { return }
                            finished = true
                            UserDefaults.standard.set(true, forKey: "stats_reported")
                            queue.asyncAfter(deadline: .now() + 0.3) { conn.cancel() }
                        })
                    }
                })
            case .failed, .cancelled:
                fail()
            default:
                break
            }
        }
        conn.start(queue: queue)
    }

    private static func utf(_ s: String) -> Data {
        var d = Data([UInt8((s.utf8.count >> 8) & 0xff), UInt8(s.utf8.count & 0xff)])
        d.append(Data(s.utf8))
        return d
    }

    private static func packet(type: UInt8, body: Data) -> Data {
        var d = Data([type])
        var n = body.count
        repeat {
            var b = UInt8(n % 128)
            n /= 128
            if n > 0 { b |= 0x80 }
            d.append(b)
        } while n > 0
        d.append(body)
        return d
    }

    private static func connectPacket(clientId: String) -> Data {
        var body = utf("MQTT")
        body.append(Data([4, 2, 0, 60])) // MQTT 3.1.1, clean session
        body.append(utf(clientId))
        return packet(type: 0x10, body: body)
    }

    private static func publishPacket(topic: String, payload: String, retained: Bool) -> Data {
        var body = utf(topic)
        body.append(Data(payload.utf8))
        return packet(type: retained ? 0x31 : 0x30, body: body)
    }
}
