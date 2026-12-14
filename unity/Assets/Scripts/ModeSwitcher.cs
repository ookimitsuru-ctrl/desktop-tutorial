using UnityEngine;

/// 遠距離の AR プレビューと、会場での全画面フル再生を切り替える。
public class ModeSwitcher : MonoBehaviour
{
    public VenueGeofence geofence;
    public DistanceVolume preview;
    public GameObject arPreviewRoot;     // AR 上に浮かぶ映像
    public GameObject fullScreenRoot;    // 全画面表示
    public AudioSource fullSongSource;   // フルコーラス

    void OnEnable()
    {
        geofence.DistanceChanged += preview.UpdateDistance;
        geofence.InsideChanged += OnInsideChanged;
    }

    void OnDisable()
    {
        geofence.DistanceChanged -= preview.UpdateDistance;
        geofence.InsideChanged -= OnInsideChanged;
    }

    void Start()
    {
        SetMode(false);
        preview.StartPreview();
    }

    void OnInsideChanged(bool inside) => SetMode(inside);

    void SetMode(bool inside)
    {
        arPreviewRoot.SetActive(!inside);
        fullScreenRoot.SetActive(inside);
        if (inside)
        {
            preview.GetComponent<AudioSource>().Stop();
            fullSongSource.Play();
        }
        else
        {
            fullSongSource.Stop();
        }
    }
}
