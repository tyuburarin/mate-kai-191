# mate改191

ChMate **0.8.10.191 dev 専用** の Haiagaru 分割版（mate改 のバージョン別バリアント）。
Morphe Manager が記憶したパッチ選択をバージョン互換より優先する挙動への対処として、通常版（mate改、191/226/242 対応）から 191 専用に分離したもの。

- 対象: ChMate 0.8.10.191 dev のみ（互換 targets を 191 だけに絞ってある）
- 分割31機能は通常版と同一（全てデフォルトOFF）
- パッケージ名変更パッチのデフォルトを `jp.co.airfront.android.a2chMate.mate191`／アプリ名 `mate改191` に変更済み。純正 ChMate・242 用 Haiagaru（`.haiagaru`）と並べて第三のアプリとしてインストールできる
- ベース: 上流タグ **1.56.1**（このリポジトリには上流との差分ファイルのみを収録）
- 収録物: 分割済み `HaiagaruPatch.kt`（targets 絞り込み済み）、`Split*.kt`（31ファイル）、`ChangeChMatePackageNamePatch.kt`（デフォルト変更）、targets を絞った `ImgurWebUploadPatch.kt`／`VideoViewerPatch.kt`、表示名を変更した `patches/build.gradle.kts`
- Morphe パッチソースとしても利用可能（ルートの patches-bundle.json）

Original: https://github.com/areteruhiro/Haiagaru-Morphe (GPL-3.0)
通常版: https://github.com/tyuburarin/mate-kai
