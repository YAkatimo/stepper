import SwiftUI

struct WorkoutView: View {
    @EnvironmentObject var store: WorkoutStore
    @EnvironmentObject var manager: StairWorkoutManager
    @State private var pocketLock = false

    private let loadPresets: [Double] = [0, 5, 10, 15, 20]

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    statusBanner
                    extraLoadBar
                    heroCard
                    secondaryMetrics
                    if !manager.completedSets.isEmpty {
                        completedSetsSection
                    }
                    controlsSection
                }
                .padding()
            }
            .navigationTitle("梯步 · 爬楼锻炼")
            .navigationBarTitleDisplayMode(.inline)
        }
    }

    private var statusBanner: some View {
        let color: Color = switch manager.phase {
        case .idle: .gray
        case .climbing: .green
        case .waiting: .orange
        case .elevatorDown: .cyan
        }
        let subtitle = if !manager.isRunning {
            manager.hasAltimeter
                ? "气压计 + CoreMotion 已就绪，支持自动识别爬楼与电梯"
                : "CoreMotion 计步与加速度识别已就绪"
        } else if manager.isPausedManually {
            "已手动暂停"
        } else {
            switch manager.phase {
            case .climbing: "第 \(manager.currentSetIndex) 组 · 整层轻微震动提示"
            case .elevatorDown: "检测到电梯下行 · 到站开爬自动进入下一组"
            case .waiting: "继续迈步续记本组，静止或乘电梯自动切组"
            case .idle: ""
            }
        }

        return HStack(spacing: 12) {
            Circle()
                .fill(color)
                .frame(width: 12, height: 12)
            VStack(alignment: .leading, spacing: 2) {
                Text(manager.isPausedManually ? "已手动暂停" : manager.phase.rawValue)
                    .font(.headline)
                Text(subtitle)
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer()
        }
        .padding()
        .background(Color(.secondarySystemBackground))
        .clipShape(RoundedRectangle(cornerRadius: 16))
    }

    private var extraLoadBar: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("当前负重")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                Spacer()
                Text(store.config.extraLoadKg > 0 ? "+\(Int(store.config.extraLoadKg)) kg" : "无负重")
                    .font(.subheadline.bold())
                    .foregroundStyle(store.config.extraLoadKg > 0 ? .orange : .secondary)
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(loadPresets, id: \.self) { preset in
                        let selected = Int(store.config.extraLoadKg) == Int(preset)
                        Button {
                            store.config.extraLoadKg = preset
                            store.saveConfig()
                        } label: {
                            Text(preset == 0 ? "无负重" : "+\(Int(preset)) kg")
                                .font(.subheadline.weight(.medium))
                                .padding(.horizontal, 12)
                                .padding(.vertical, 6)
                                .background(selected ? Color.green.opacity(0.25) : Color(.tertiarySystemFill))
                                .foregroundStyle(selected ? .green : .primary)
                                .clipShape(Capsule())
                        }
                    }
                }
            }
        }
    }

    private var heroCard: some View {
        VStack(spacing: 14) {
            Text("累计爬升")
                .font(.subheadline)
                .foregroundStyle(.secondary)
            HStack(alignment: .lastTextBaseline, spacing: 4) {
                Text(String(format: "%.1f", manager.estimatedTotalFloors))
                    .font(.system(size: 56, weight: .heavy, design: .rounded))
                    .foregroundStyle(.green)
                Text("层")
                    .font(.title2.bold())
                    .foregroundStyle(.secondary)
            }
            HStack {
                subMetric(title: "有效爬楼", value: formatDuration(manager.activeDurationSeconds))
                Spacer()
                subMetric(title: "总用时", value: formatDuration(manager.totalDurationSeconds))
                Spacer()
                subMetric(title: "当前组", value: "第 \(manager.currentSetIndex) 组")
            }
            .padding(.horizontal)
        }
        .padding(.vertical, 22)
        .padding(.horizontal)
        .background(Color(.secondarySystemBackground))
        .clipShape(RoundedRectangle(cornerRadius: 20))
    }

    private func subMetric(title: String, value: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.headline.bold())
            Text(title).font(.caption2).foregroundStyle(.secondary)
        }
    }

    private var secondaryMetrics: some View {
        HStack(spacing: 10) {
            metricBox(title: "总步数", value: "\(manager.totalSteps)", sub: "本组 \(manager.currentSetSteps) 步")
            metricBox(title: "相对高度", value: String(format: "%.1fm", manager.relativeAltitudeMeters), sub: manager.hasAltimeter ? "气压计" : "无气压计")
            metricBox(
                title: "估算热量",
                value: String(format: "%.0f", manager.estimatedCaloriesKcal),
                sub: store.config.extraLoadKg > 0 ? "含 +\(Int(store.config.extraLoadKg))kg" : "kcal"
            )
        }
    }

    private func metricBox(title: String, value: String, sub: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.caption2).foregroundStyle(.secondary)
            Text(value).font(.title3.bold())
            Text(sub).font(.caption2).foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(Color(.secondarySystemBackground))
        .clipShape(RoundedRectangle(cornerRadius: 14))
    }

    private var completedSetsSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("已完成组数 (\(manager.completedSets.count))")
                .font(.subheadline)
                .foregroundStyle(.secondary)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(manager.completedSets) { set in
                        VStack(alignment: .leading, spacing: 2) {
                            Text("第 \(set.setIndex) 组").font(.caption.bold())
                            Text("\(String(format: "%.1f", set.estimatedFloors))层 · \(formatDuration(set.durationSeconds))")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(Color(.tertiarySystemFill))
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                    }
                }
            }
        }
    }

    private var controlsSection: some View {
        VStack(spacing: 10) {
            if !manager.isRunning {
                Button {
                    manager.startWorkout()
                } label: {
                    Label("开始爬楼锻炼", systemImage: "play.fill")
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                }
                .buttonStyle(.borderedProminent)
                .tint(.green)
            } else if pocketLock {
                Button {
                    pocketLock = false
                } label: {
                    Label("已防误触锁定 · 点击解锁", systemImage: "lock.open")
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                }
                .buttonStyle(.bordered)
            } else {
                HStack(spacing: 10) {
                    Button {
                        manager.togglePause()
                    } label: {
                        Label(manager.isPausedManually ? "继续" : "暂停", systemImage: manager.isPausedManually ? "play.fill" : "pause.fill")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                    }
                    .buttonStyle(.bordered)

                    Button {
                        manager.completeCurrentSetManually()
                    } label: {
                        Label("切下一组", systemImage: "forward.end.fill")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                    }
                    .buttonStyle(.bordered)
                    .disabled(manager.currentSetSteps < 5)
                }

                HStack(spacing: 10) {
                    Button {
                        pocketLock = true
                    } label: {
                        Label("放兜防误触", systemImage: "lock.fill")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                    }
                    .buttonStyle(.bordered)

                    Button(role: .destructive) {
                        manager.stopWorkout()
                    } label: {
                        Label("结束并保存", systemImage: "stop.fill")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.red)
                }
            }
        }
    }
}

func formatDuration(_ seconds: Int) -> String {
    let h = seconds / 3600
    let m = (seconds % 3600) / 60
    let s = seconds % 60
    return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%02d:%02d", m, s)
}
