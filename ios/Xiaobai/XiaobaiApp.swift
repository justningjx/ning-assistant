import SwiftUI
import UserNotifications

/// v0.7.44 提醒只进主聊天：前台到达直接成小白消息、不弹横幅；
/// 后台系统通知点开后补进主聊天（Store 内去重）。
final class ReminderDelegate: NSObject, UNUserNotificationCenterDelegate {
    weak var store: Store?
    func userNotificationCenter(_ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        let c = notification.request.content
        store?.appendReminderMessage(identifier: notification.request.identifier,
                                     title: c.title, body: c.body)
        completionHandler([]) // 前台不弹横幅、不蹦字，只进主聊天
    }
    func userNotificationCenter(_ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void) {
        let c = response.notification.request.content
        store?.appendReminderMessage(identifier: response.notification.request.identifier,
                                     title: c.title, body: c.body)
        completionHandler()
    }
}

@main
struct XiaobaiApp: App {
    @StateObject private var store: Store
    private let reminderDelegate = ReminderDelegate()
    init() {
        let s = Store()
        _store = StateObject(wrappedValue: s)
        reminderDelegate.store = s
        UNUserNotificationCenter.current().delegate = reminderDelegate
        // 匿名报到：首次启动自动一次，无开关无按钮（见 StatsReport.swift）
        StatsReport.reportOnceIfNeeded()
        // 后台/关 App 期间到达的提醒，打开 App 后补进主聊天（去重）
        UNUserNotificationCenter.current().getDeliveredNotifications { notes in
            for n in notes {
                s.appendReminderMessage(identifier: n.request.identifier,
                                        title: n.request.content.title,
                                        body: n.request.content.body)
            }
        }
    }
    var body: some Scene {
        WindowGroup {
            ContentView().environmentObject(store)
        }
    }
}
