using UnityEngine;

/// 会場までの距離で音量を変え、遠いときはサビ区間をループ再生する。
[RequireComponent(typeof(AudioSource))]
public class DistanceVolume : MonoBehaviour
{
    public float maxDistanceMeters = 500f;   // これより遠いと無音に近い
    public float loopStartSec = 30f;         // サビ開始
    public float loopEndSec = 45f;           // サビ終了
    public float minVolume = 0.05f;

    AudioSource source;

    void Awake()
    {
        source = GetComponent<AudioSource>();
        source.loop = false;
    }

    /// distanceMeters: 端末と会場の距離
    public void UpdateDistance(float distanceMeters)
    {
        float t = Mathf.Clamp01(1f - distanceMeters / maxDistanceMeters);
        source.volume = Mathf.Lerp(minVolume, 1f, t);
    }

    void Update()
    {
        if (!source.isPlaying) return;
        if (source.time >= loopEndSec) source.time = loopStartSec;
    }

    public void StartPreview()
    {
        source.time = loopStartSec;
        source.Play();
    }
}
