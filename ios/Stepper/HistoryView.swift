import SwiftUI

struct HistoryView: View {
    @EnvironmentObject var store: WorkoutStore
    @State private var expandedIds: Set<UUID> = []

    var body: some View {
        NavigationStack {
            List {
                summarySection
                if store.sessions.isEmpty {
                    Text("暂无爬楼记录，完成锻炼并保存后会显示在这里")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(store.sessions) { session in
                        sessionRow(session)
                    }
                    .onDelete { offsets in
                        offsets.map { store.sessions[$0].id }.forEach { store.deleteSession(id: $0) }
                    }
                }
            }
            .navigationTitle("锻炼记录")
            .navigationBarTitleDisplayMode(.inline)
        }
    }

    private var summarySection: some View {
        let totalFloors = store.sessions.reduce(0.0) { $0 + $1.estimatedFloors }
        let totalKcal = store.sessions.reduce(0.0) { $0 + $1.estimatedCaloriesKcal }

        return HStack {
            stat(title: "总次数", value: "\(store.sessions.count) 次")
            Spacer()
            stat(title: "累计爬升", value: String(format: "%.1f 层", totalFloors))
            Spacer()
            stat(title: "累计热量", value: String(format: "%.0f kcal", totalKcal))
        }
        .padding(.vertical, 6)
    }

    private func stat(title: String, value: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.headline.bold()).foregroundStyle(.green)
            Text(title).font(.caption2).foregroundStyle(.secondary)
        }
    }

    private func sessionRow(_ session: WorkoutSession) -> some View {
        let expanded = expandedIds.contains(session.id)
        let loadText = session.extraLoadKg > 0 ? " · 负重 +\(Int(session.extraLoadKg)) kg" : ""

        return VStack(alignment: .leading, spacing: 6) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(session.startedAt.formatted(date: .abbreviated, time: .shortened))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text("\(String(format: "%.1f", session.estimatedFloors)) 层 · \(session.sets.count) 组")
                        .font(.headline)
                }
                Spacer()
                Image(systemName: expanded ? "chevron.up" : "chevron.down")
                    .foregroundStyle(.secondary)
            }
            Text("有效 \(formatDuration(session.activeDurationSeconds)) · \(session.totalSteps) 步 · \(String(format: "%.0f", session.estimatedCaloriesKcal)) kcal\(loadText)")
                .font(.caption)
                .foregroundStyle(.secondary)

            if expanded && !session.sets.isEmpty {
                Divider()
                ForEach(session.sets) { set in
                    HStack {
                        Text("第 \(set.setIndex) 组").font(.caption)
                        Spacer()
                        Text("\(String(format: "%.1f", set.estimatedFloors)) 层 (\(set.steps) 步) · \(formatDuration(set.durationSeconds))")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .contentShape(Rectangle())
        .onTapGesture {
            if expanded {
                expandedIds.remove(session.id)
            } else {
                expandedIds.insert(session.id)
            }
        }
    }
}
