# mate改191（Haiagaru 分割版・ChMate 191 専用バリアント）— ビルド指示（PC Codex 向け）

## 目的
通常版 mate改（191/226/242 対応）とは別に、ChMate 0.8.10.191 dev 専用のバンドルを作る。
Morphe Manager が「記憶したパッチ選択をバージョン互換より優先する」挙動のため、バージョンごとにバンドルを分けて対処する（piko / piko-oldx と同じ方針）。

## ベース
- 上流 areteruhiro/Haiagaru-Morphe の **タグ 1.56.1** を新規チェックアウトすること。
- この ZIP は mate改 1.56.1 用 overlay（分割31件＋表示名 mate改）への差分込みの完全な overlay。ベースへそのまま上書き適用する。

## 通常版 mate改 overlay からの変更点（この3点だけ）
1. 互換 targets を **0.8.10.191 dev のみ**に絞った（226 / 242 の AppTarget を削除）。対象は3ファイル:
   - `HaiagaruPatch.kt`（`chMateCompatibility`）
   - `ImgurWebUploadPatch.kt`（`imgurWebCompatibility`）
   - `VideoViewerPatch.kt`（インラインの Compatibility）
   バンドル内の全パッチの targets をマネージャーが合算して表示するため、1つでも残すと 226/242 が候補に出続ける。全て絞ること。分割の内容自体は通常版と同一。
2. `patches/src/main/kotlin/app/morphe/patches/chmate/ChangeChMatePackageNamePatch.kt`（差し替え追加）
   - デフォルトのパッケージ名を `jp.co.airfront.android.a2chMate.mate191` に変更（通常版／純正 Haiagaru の `.haiagaru` と衝突させず、第三のアプリとして共存させるため）。
   - アプリ名のデフォルトを `mate改191` に変更。
3. `patches/build.gradle.kts`
   - バンドル表示名を `mate改191` に変更。

## ビルド手順（厳守）
認証・Android SDK の設定後に、プロジェクトルートで必ずこのコマンドを使うこと：

```
.\gradlew.bat :patches:buildAndroid --no-daemon --max-workers=1
```

- 生成物：`patches/build/libs/patches-1.56.1.mpp`
- **前回の失敗の再発防止**：別タスクでビルドすると生成 .mpp に `classes.dex` が含まれず、Morphe Manager でパッチ0件になる。Android 用バンドルの dex 化は `buildAndroid` タスクの工程に含まれる。
- ビルド後、生成 .mpp の**ルートに `classes.dex` が存在すること**と、MANIFEST.MF の `Name:` が `mate改191`、`Version:` が `1.56.1` であることを確認し、結果に明記すること。満たさなければ成功として扱わず、その旨を報告すること。

## ルール
- ソースコードは変更しないこと。コンパイルエラーが出たら、エラー文をそのまま報告すること（勝手に直さない）。
- 実機確認・動画確認は不要（ユーザーが自分でやる）。報告はコード変更点と生成物の確認結果まで。

## 改訂 2026-11-29: 設定画面の入口を本体へ移動
- `patchInlineSettingsEntry`（ChMate 設定画面への「Haiagaru設定」入口）を、分割パッチ「テーマ・見た目・設定まわり」から本体 `haiagaruPatch`（`haiagaruBytecodePatch`）へ移動。テーマ系を選ばなくても設定入口が常時表示される。
- 「テーマ・見た目・設定まわり」の説明文から「設定画面の入口」を除去。
- リリース .mpp は classes.dex の smali 編集で同変更を反映（PC ビルドなし）。本体 execute 先頭に呼び出しを追加し、テーマ側の呼び出しを除去、逆アセンブルで検証済み。

## 改訂 2026-11-29: 連投規制の無効化を本体へ追加（191のみ）
- ChMate 本体組み込みの連投規制（0.8.10.174以降、5ch以外でも作動）は、191 の投稿実行メソッド `o/p9ExternalSyntheticLambda6.b()` 内で難読化先クラスの判定 (Boolean) が true のときに「連投防止のため書き込みをキャンセルしました。5～15分後にもう一度お試しください。」で投稿をキャンセルする仕組み（状態はメモリ上のみ、タスクキルでリセット）。
- 本体 `haiagaruPatch` の 191 ブロックに `patchLegacy191PostIntervalRestriction()` を追加: 同メソッド内の `Boolean.booleanValue()` 呼び出し（1箇所のみ）の結果レジスタを直後に `const/4 v<reg>, 0x0` で上書きし、規制判定を常時 false 化する。500ms の二重実行ガードと約3秒のリクエスト間隔制御は変更しない。
- 226/242 の投稿まわりは構造が別で未対応（対象 APK での検証が取れ次第追加）。
- リリース .mpp は classes.dex の smali 編集で同変更を反映（PC ビルドなし）。新関数の追加＋本体 execute への呼び出し挿入を行い、逆アセンブルで検証済み。

## 改訂 2026-11-29: 未選択の分割パッチの設定項目を隠す（設定ゲート）
- mate改本体と同一の改訂。拡張に `SplitGate` を新設し、未適用の分割に属する設定項目を Haiagaru設定から隠す（マーカー `assets/haiagaru/<slug>/installed` の有無で判定、設定値は保持）。
- リリース .mpp は PC Gradle ビルド（設定ゲート版）から組み直し: 拡張エントリは新ビルドのもの、classes.dex は従来どおり 191 限定化（互換性宣言3箇所を 191 のみに絞り込み）＋パッケージ名／アプリ名デフォルト（mate191 / mate改191）を smali 編集で再適用し、逆アセンブルで検証済み。
