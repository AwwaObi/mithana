import CoreLocation
import SwiftUI

/// Searchable list of Saudi cities, plus "my current location" (GPS).
struct CityPicker: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @StateObject private var location = LocationService()
    @State private var query = ""

    private var cities: [City] {
        query.isEmpty ? Cities.all : Cities.all.filter { $0.name.contains(query) }
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button {
                        location.request { place in
                            model.place = place
                            dismiss()
                        }
                    } label: {
                        HStack {
                            Label("استخدم موقعي الحالي", systemImage: "location.fill")
                            Spacer()
                            if location.busy { ProgressView() }
                        }
                    }
                    .disabled(location.busy)
                    if let message = location.message {
                        Text(message).font(AppFont.font(13)).foregroundStyle(.secondary)
                    }
                }
                Section("المدن") {
                    ForEach(cities) { city in
                        Button {
                            model.place = city.place
                            dismiss()
                        } label: {
                            HStack {
                                Text(city.name).foregroundStyle(.primary)
                                Spacer()
                                if model.place == city.place {
                                    Image(systemName: "checkmark").foregroundStyle(Color.accentColor)
                                }
                            }
                        }
                    }
                }
            }
            .searchable(text: $query, prompt: "ابحث عن مدينة")
            .navigationTitle("المدينة")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("إغلاق") { dismiss() }
                }
            }
        }
        .environment(\.layoutDirection, .rightToLeft)
        .font(AppFont.font(16))
    }
}

/// One accurate GPS fix, named after the neighbourhood or city.
final class LocationService: NSObject, ObservableObject, CLLocationManagerDelegate {
    @Published private(set) var busy = false
    @Published private(set) var message: String?

    private let manager = CLLocationManager()
    private var completion: ((Place) -> Void)?

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBest
    }

    func request(_ done: @escaping (Place) -> Void) {
        completion = done
        message = nil
        busy = true
        switch manager.authorizationStatus {
        case .notDetermined:
            manager.requestWhenInUseAuthorization()
        case .denied, .restricted:
            fail("اسمح للتطبيق بالموقع من الإعدادات ← الأذان ← الموقع")
        default:
            message = "جارٍ تحديد موقعك…"
            manager.requestLocation()
        }
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        guard busy else { return }
        switch manager.authorizationStatus {
        case .authorizedWhenInUse, .authorizedAlways:
            message = "جارٍ تحديد موقعك…"
            manager.requestLocation()
        case .denied, .restricted:
            fail("لم يتم منح إذن الموقع")
        default:
            break
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard busy, let loc = locations.last else { return }
        CLGeocoder().reverseGeocodeLocation(loc, preferredLocale: Locale(identifier: "ar")) { [weak self] marks, _ in
            let mark = marks?.first
            let name = mark?.subLocality ?? mark?.locality ?? mark?.administrativeArea ?? "موقعي"
            let place = Place(
                name: name,
                lat: loc.coordinate.latitude,
                lng: loc.coordinate.longitude,
                zone: mark?.timeZone?.identifier
            )
            DispatchQueue.main.async {
                guard let self else { return }
                self.busy = false
                self.message = nil
                self.completion?(place)
                self.completion = nil
            }
        }
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        fail("تعذّر تحديد الموقع، تأكد أن خدمة الموقع شغالة")
    }

    private func fail(_ text: String) {
        DispatchQueue.main.async {
            self.busy = false
            self.message = text
            self.completion = nil
        }
    }
}
