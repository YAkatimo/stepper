import SwiftUI

struct CalibrationView: View {
    @EnvironmentObject var store: WorkoutStore
    @EnvironmentObject var manager: StairWorkoutManager
    @EnvironmentObject var healthSync: HealthSyncManager

    var body: some View {
        NavigationStack {
            Form {
                Section("垂直加速度实时波形 (G)") {
                    HStack {
                        Text("当前垂直加速度")
                        Spacer()
                        Text(String(format: "%+.3f G", manager.verticalAccelG))
                            .font(.headline.monospacedDigit())
                            .foregroundStyle(.green)
                    }
                    WaveformCanvas(samples: manager.accelWaveform, threshold: store.config.elevatorDownThresholdG)
                        .frame(height: 120)
                }

                Section("个人与负重参数") {
                    VStack(alignment: .leading) {
                        HStack {
                            Text("每层楼高度（气压计折算）")
                            Spacer()
                            Text(String(format: "%.1f 米/层", store.config.metersPerFloor)).bold()
                        }
                        Slider(value: $store.config.metersPerFloor, in: 2.4...4.5, step: 0.1)
                    }
                    Stepper("每层台阶数（兜底）：\(store.config.stepsPerFloor) 步", value: $store.config.stepsPerFloor, in: 10...30)
                    VStack(alignment: .leading) {
                        HStack {
                            Text("体重")
                            Spacer()
                            Text("\(Int(store.config.userWeightKg)) kg").bold()
                        }
                        Slider(value: $store.config.userWeightKg, in: 40...130, step: 1)
                    }
                    VStack(alignment: .leading) {
                        HStack {
                            Text("额外负重")
                            Spacer()
                            Text(store.config.extraLoadKg > 0 ? "+\(Int(store.config.extraLoadKg)) kg" : "无负重").bold()
                        }
                        Slider(value: $store.config.extraLoadKg, in: 0...50, step: 1)
                    }
                }

                Section("电梯与自动切组") {
                    Stepper("静止自动切组：\(store.config.autoSplitSeconds) 秒", value: $store.config.autoSplitSeconds, in: 8...45)
                    VStack(alignment: .leading) {
                        HStack {
                            Text("电梯下行启动阈值")
                            Spacer()
                            Text(String(format: "%.3f G", store.config.elevatorDownThresholdG)).bold()
                        }
                        Slider(value: $store.config.elevatorDownThresholdG, in: -0.08...(-0.005), step: 0.005)
                    }
                    Toggle("轻微震动提示", isOn: $store.config.hapticEnabled)
                }

                Section("苹果健康与健身同步") {
                    Toggle("结束锻炼后自动同步到苹果健康", isOn: $store.config.syncToAppleHealth)
                    HStack {
                        Text("HealthKit 状态")
                        Spacer()
                        Text(healthSync.statusMessage)
                            .font(.caption)
                            .foregroundStyle(healthSync.isAuthorized ? .green : .orange)
                            .multilineTextAlignment(.trailing)
                    }
                    Button("请求 / 检查苹果健康写入权限") {
                        Task {
                            _ = await healthSync.requestAuthorization()
                        }
                    }
                    Text("提示：如果免费侧载签名被苹果限制了 HealthKit 权限，可在「记录」页展开任意锻炼，点击「通过快捷指令记入健康」作为备用同步方式。")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }

                Section("传感器支持情况") {
                    HStack {
                        Text("气压计 (CMAltimeter)")
                        Spacer()
                        Text(manager.hasAltimeter ? "支持" : "无").foregroundStyle(manager.hasAltimeter ? .green : .secondary)
                    }
                    HStack {
                        Text("计步器 (CMPedometer)")
                        Spacer()
                        Text(manager.hasPedometer ? "支持" : "无").foregroundStyle(manager.hasPedometer ? .green : .secondary)
                    }
                }
            }
            .navigationTitle("校准与调试")
            .navigationBarTitleDisplayMode(.inline)
            .onChange(of: store.config) { _ in
                store.saveConfig()
            }
            .onAppear {
                manager.startCalibrationPreview()
            }
            .onDisappear {
                manager.stopCalibrationPreview()
            }
        }
    }
}

private struct WaveformCanvas: View {
    let samples: [Double]
    let threshold: Double

    var body: some View {
        Canvas { context, size in
            let minR = -0.10
            let maxR = 0.10
            func mapY(_ v: Double) -> CGFloat {
                let clamped = min(max(v, minR), maxR)
                let norm = (clamped - minR) / (maxR - minR)
                return size.height * (1.0 - norm)
            }

            let zeroY = mapY(0)
            var zeroPath = Path()
            zeroPath.move(to: CGPoint(x: 0, y: zeroY))
            zeroPath.addLine(to: CGPoint(x: size.width, y: zeroY))
            context.stroke(zeroPath, with: .color(.gray.opacity(0.4)), lineWidth: 1)

            let threshY = mapY(threshold)
            var threshPath = Path()
            threshPath.move(to: CGPoint(x: 0, y: threshY))
            threshPath.addLine(to: CGPoint(x: size.width, y: threshY))
            context.stroke(threshPath, with: .color(.red), style: StrokeStyle(lineWidth: 1.5, dash: [6, 4]))

            guard samples.count >= 2 else { return }
            var wavePath = Path()
            let stepX = size.width / CGFloat(samples.count - 1)
            for (idx, val) in samples.enumerated() {
                let pt = CGPoint(x: CGFloat(idx) * stepX, y: mapY(val))
                if idx == 0 { wavePath.move(to: pt) } else { wavePath.addLine(to: pt) }
            }
            context.stroke(wavePath, with: .color(.green), lineWidth: 2)
        }
    }
}
