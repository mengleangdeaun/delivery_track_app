import Foundation
import CoreLocation

@objc public class LocationManager: NSObject, CLLocationManagerDelegate {
    public static let shared = LocationManager()
    
    private let locationManager = CLLocationManager()
    private var authToken: String?
    private var baseUrl: String?
    
    public var onLocationUpdate: ((Double, Double, Double, Double, Double) -> Void)?
    
    private override init() {
        super.init()
        locationManager.delegate = self
        locationManager.desiredAccuracy = kCLLocationAccuracyBest
        locationManager.distanceFilter = kCLDistanceFilterNone
        
        // Configure background execution modes
        if #available(iOS 9.0, *) {
            locationManager.allowsBackgroundLocationUpdates = true
        }
        locationManager.pausesLocationUpdatesAutomatically = false
    }
    
    public func startTracking(token: String, baseUrl: String) {
        self.authToken = token
        self.baseUrl = baseUrl
        
        // Ask for permissions
        locationManager.requestAlwaysAuthorization()
        locationManager.startUpdatingLocation()
        print("DLVR: Started iOS Location Tracking with baseUrl: \(baseUrl)")
    }
    
    public func stopTracking() {
        locationManager.stopUpdatingLocation()
        print("DLVR: Stopped iOS Location Tracking")
    }
    
    // MARK: - CLLocationManagerDelegate
    public func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let location = locations.last else { return }
        
        let lat = location.coordinate.latitude
        let lng = location.coordinate.longitude
        let speed = location.speed > 0 ? location.speed : 0.0 // m/s
        let heading = location.course >= 0 ? location.course : 0.0 // degrees [0, 360)
        let accuracy = location.horizontalAccuracy
        
        print("DLVR: GPS Update: Lat=\(lat), Lng=\(lng), Speed=\(speed) m/s, Course=\(heading)")
        
        // 1. Notify the plugin to push coordinate events to the React WebView
        onLocationUpdate?(lat, lng, speed, heading, accuracy)
        
        // 2. Perform background POST directly to Laravel REST API
        sendLocationToServer(lat: lat, lng: lng, speed: speed, heading: heading)
    }
    
    public func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        print("DLVR: Location error: \(error.localizedDescription)")
    }
    
    private func sendLocationToServer(lat: Double, lng: Double, speed: Double, heading: Double) {
        guard let token = authToken, let baseUrlString = baseUrl else { return }
        
        var cleanBaseUrl = baseUrlString
        // Resolve emulator/localhost issues
        if cleanBaseUrl.contains("localhost") || cleanBaseUrl.contains("127.0.0.1") {
            cleanBaseUrl = cleanBaseUrl.replacingOccurrences(of: "localhost", with: "127.0.0.1")
        }
        
        guard let url = URL(string: cleanBaseUrl + "/api/driver/location") else { return }
        
        var request = URLRequest(url: url)
        request.httpMethod = "PATCH"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        
        let payload: [String: Any] = [
            "latitude": lat,
            "longitude": lng,
            "speed": speed,
            "heading": heading
        ]
        
        do {
            request.httpBody = try JSONSerialization.data(withJSONObject: payload, options: [])
        } catch {
            print("DLVR: Serialisation error: \(error.localizedDescription)")
            return
        }
        
        let task = URLSession.shared.dataTask(with: request) { data, response, error in
            if let error = error {
                print("DLVR: Server send error: \(error.localizedDescription)")
                return
            }
            if let httpResponse = response as? HTTPURLResponse {
                print("DLVR: Server responded: \(httpResponse.statusCode)")
            }
        }
        task.resume()
    }
}
