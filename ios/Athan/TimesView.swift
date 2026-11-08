import SwiftUI

/// Today's times with a hero card for the next prayer (or the iqama countdown after an adhan).
struct TimesView: View {
    @EnvironmentObject private var model: AppModel
    @AppStorage(Keys.use24h, store: Store.defaults) private var use24h = false
    @State private var pickingCity = false

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let now = context.date
            let snap = WidgetSnapshot(now: now, place: model.place)
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    hero(snap)
                    Text("أوقات اليوم")
                        .font(AppFont.font(15, .semibold))
                        .foregroundStyle(Color.accentColor)
                        .padding(.top, 8)
                        .padding(.horizontal, 8)
                    ForEach(Prayer.allCases) { p in
                        row(p, snap)
                    }
                    Text("تقويم أم القرى · الأوقات الرسمية في المملكة")
                        .font(AppFont.font(12))
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity)
                        .padding(.top, 4)
                }
                .padding(16)
            }
            .background(Color(.systemGroupedBackground))
        }
        .toolbar(.hidden, for: .navigationBar)
        .sheet(isPresented: $pickingCity) {
            CityPicker().environmentObject(model)
        }
    }

    private func hero(_ s: WidgetSnapshot) -> some View {
        let place = s.place
        let start = s.iqamaWindow?.adhan ?? Times.previous(before: s.next, place: place)
        let total = s.focusTime.timeIntervalSince(start)
        let progress = total > 0 ? min(max(s.now.timeIntervalSince(start) / total, 0), 1) : 0
        let dim = Color.white.opacity(0.7)

        return ZStack(alignment: .bottomTrailing) {
            KaabaShape()
                .fill(Color.gold.opacity(0.14))
                .frame(width: 96, height: 104)
                .padding(.trailing, 22)
                .padding(.bottom, 46)

            VStack(alignment: .leading, spacing: 0) {
                Button { pickingCity = true } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "location.fill").foregroundStyle(Color.gold)
                        Text(place.name)
                        Image(systemName: "chevron.down").font(.caption2.weight(.bold)).foregroundStyle(dim)
                    }
                    .font(AppFont.font(15, .semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(Color.white.opacity(0.12), in: Capsule())
                }

                Text(Times.header(s.now, place: place))
                    .font(AppFont.font(14))
                    .foregroundStyle(dim)
                    .padding(.top, 14)
                Text(Times.gregorian(s.now, place: place))
                    .font(AppFont.font(14))
                    .foregroundStyle(dim)

                Text(s.heading)
                    .font(AppFont.font(14, .medium))
                    .foregroundStyle(dim)
                    .padding(.top, 22)
                HStack(alignment: .firstTextBaseline, spacing: 12) {
                    Text(s.focusName).font(AppFont.font(36, .bold)).foregroundStyle(.white)
                    Text(Times.time(s.focusTime, ampm: true, place: place))
                        .font(AppFont.font(20, .bold))
                        .foregroundStyle(Color.gold)
                }
                if let window = s.iqamaWindow {
                    Text("الأذان " + Times.time(window.adhan, ampm: true, place: place))
                        .font(AppFont.font(14)).foregroundStyle(dim)
                } else if let iq = Times.iqama(s.next.prayer, adhan: s.next.time, place: place) {
                    Text("الإقامة " + Times.time(iq, ampm: true, place: place))
                        .font(AppFont.font(14)).foregroundStyle(dim)
                }

                Text(Times.countdown(from: s.now, to: s.target))
                    .font(AppFont.font(46, .bold))
                    .monospacedDigit()
                    .foregroundStyle(.white)
                    .padding(.top, 2)

                ProgressView(value: progress)
                    .tint(Color.gold)
                    .padding(.top, 14)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(22)
        }
        .background(
            LinearGradient(colors: [.heroStart, .heroEnd], startPoint: .topLeading, endPoint: .bottomTrailing)
        )
        .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
    }

    private func row(_ p: Prayer, _ s: WidgetSnapshot) -> some View {
        let place = s.place
        let adhan = s.today[p.rawValue]
        let sameDay = Times.calendar(place).isDate(s.iqamaWindow?.adhan ?? s.next.time, inSameDayAs: s.now)
        let current = sameDay && p == s.focus
        let iqama = Times.iqama(p, adhan: adhan, place: place)

        return HStack(spacing: 14) {
            Image(systemName: p.symbol)
                .font(.system(size: 18))
                .foregroundStyle(Color.accentColor)
                .frame(width: 44, height: 44)
                .background(Color.accentColor.opacity(0.12), in: Circle())
            VStack(alignment: .leading, spacing: 2) {
                Text(Times.name(p, on: s.now, place: place)).font(AppFont.font(17, .semibold))
                if let iqama {
                    Text("الإقامة " + Times.time(iqama, ampm: true, place: place))
                        .font(AppFont.font(13))
                        .foregroundStyle(.secondary)
                }
            }
            Spacer(minLength: 8)
            if current {
                Text(s.iqamaWindow == nil ? "القادمة" : "الإقامة")
                    .font(AppFont.font(12, .semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(Color.accentColor, in: Capsule())
            }
            Text(Times.time(adhan, ampm: true, place: place))
                .font(AppFont.font(22, .bold))
                .monospacedDigit()
        }
        .padding(14)
        .background(
            current ? Color.accentColor.opacity(0.14) : Color(.secondarySystemGroupedBackground),
            in: RoundedRectangle(cornerRadius: 22, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .stroke(current ? Color.accentColor : .clear, lineWidth: 1.5)
        )
    }
}
