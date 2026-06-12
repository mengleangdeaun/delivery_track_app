import Foundation
import Capacitor

@objc(BackgroundLocationPlugin)
public class BackgroundLocationPlugin: CAPPlugin {
    
    override public func load() {
        LocationManager.shared.onLocationUpdate = { [weak self] lat, lng, speed, heading, accuracy in
            self?.notifyListeners("onLocationUpdate", data: [
                "latitude": lat,
                "longitude": lng,
                "speed": speed,
                "heading": heading,
                "accuracy": accuracy
            ])
        }
    }
    
    @objc func startTracking(_ call: CAPPluginCall) {
        guard let token = call.getString("token"),
              let baseUrl = call.getString("baseUrl") else {
            call.reject("Token and baseUrl are required")
            return
        }
        
        DispatchQueue.main.async {
            LocationManager.shared.startTracking(token: token, baseUrl: baseUrl)
            call.resolve()
        }
    }
    
    @objc func stopTracking(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            LocationManager.shared.stopTracking()
            call.resolve()
        }
    }
}
