# テストシーンの組み立て手順

※ Unity での動作は未確認です。メニュー名は Unity 6 を想定しています。

## 1. 準備
1. Unity Hub で `unity/` を開く。
2. Project Settings > XR Plug-in Management で、Android は ARCore、iOS は ARKit を有効化。
3. File > New Scene で新規シーンを作成し、`Assets/Scenes/Main.unity` として保存。

## 2. AR の基本オブジェクト
- Hierarchy を右クリック > XR > AR Session
- Hierarchy を右クリック > XR > XR Origin (Mobile AR)

## 3. 空のオブジェクトとスクリプトの割り当て
| オブジェクト | 付けるもの | 設定 |
|---|---|---|
| Game 空オブジェクト `Venue` | `VenueGeofence` | 会場の緯度経度、半径（初期値 100m） |
| `PreviewAudio` | AudioSource + `DistanceVolume` | 曲を AudioSource に設定。ループ開始・終了秒、最大距離 500 |
| `FullSong` | AudioSource | フルの曲（Play On Awake はオフ） |
| `ARPreview` | 透過動画を貼った Quad（XR Origin の子） | 遠距離で映る映像 |
| `FullScreen` | Canvas + RawImage（Video Player） | 会場での全画面映像 |
| `Controller` | `ModeSwitcher` | 上の各オブジェクトをドラッグして割り当て |

## 4. 歩かずに試す方法
- `VenueGeofence` の会場座標を、今いる場所の少し先に設定して歩く。
- または `venueRadiusMeters` を大きくして、近づいたときの切り替えを確認する。
- エディタ上では GPS が使えないので、距離の確認は実機で行う。

## 5. 実機ビルド
- Android: Player Settings > Minimum API Level 24 以上を目安に。位置情報の権限が必要。
- iOS: Player Settings に Camera Usage Description と Location When In Use Usage Description を入力。
