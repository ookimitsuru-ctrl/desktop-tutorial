using System;
using System.Collections;
using UnityEngine;

/// GPS で会場の半径に入ったかを判定し、距離を通知する。
public class VenueGeofence : MonoBehaviour
{
    public double venueLat = 35.0;
    public double venueLon = 139.0;
    public float venueRadiusMeters = 100f;

    public event Action<float> DistanceChanged;
    public event Action<bool> InsideChanged;

    bool inside;

    IEnumerator Start()
    {
        if (!Input.location.isEnabledByUser) yield break;
        Input.location.Start(5f, 5f);
        while (Input.location.status == LocationServiceStatus.Initializing) yield return null;
        if (Input.location.status != LocationServiceStatus.Running) yield break;

        while (true)
        {
            var d = Input.location.lastData;
            float dist = (float)HaversineMeters(d.latitude, d.longitude, venueLat, venueLon);
            DistanceChanged?.Invoke(dist);
            bool now = dist <= venueRadiusMeters;
            if (now != inside) { inside = now; InsideChanged?.Invoke(inside); }
            yield return new WaitForSeconds(1f);
        }
    }

    public static double HaversineMeters(double lat1, double lon1, double lat2, double lon2)
    {
        const double R = 6371000;
        double dLat = (lat2 - lat1) * Math.PI / 180;
        double dLon = (lon2 - lon1) * Math.PI / 180;
        double a = Math.Sin(dLat / 2) * Math.Sin(dLat / 2) +
                   Math.Cos(lat1 * Math.PI / 180) * Math.Cos(lat2 * Math.PI / 180) *
                   Math.Sin(dLon / 2) * Math.Sin(dLon / 2);
        return R * 2 * Math.Atan2(Math.Sqrt(a), Math.Sqrt(1 - a));
    }
}
