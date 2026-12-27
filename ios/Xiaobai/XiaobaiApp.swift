import SwiftUI

@main
struct XiaobaiApp: App {
    @StateObject private var store = Store()
    init() {
        // 匿名报到：首次启动自动一次，无开关无按钮（见 StatsReport.swift）
        StatsReport.reportOnceIfNeeded()
    }
    var body: some Scene {
        WindowGroup {
            ContentView().environmentObject(store)
        }
    }
}
