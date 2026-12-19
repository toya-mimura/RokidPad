# RokidPad

Rokid AIグラス（RV101）で、外付けBluetoothキーボードを使って日本語のメモを書き、Emberに送るためのミニエディタ。

- 自作キーボード **[Peaky 8-bit](https://journal.peaky8bit.fyi/)**（[ZMK、8キーのコード入力](https://github.com/toya-mimura/zmk-config-peaky8bit)）での利用を主な目的にしている
- 一般的なBluetoothキーボード（例：Qlicks PowerKeyboard）でも使える
- 黒背景（＝グラスでは透明）に緑の等幅文字。画面は 480×640

このリポジトリには、次のアプリ・部品が入っている。

| モジュール | パッケージ | 役割 |
|---|---|---|
| `app` | `com.toyamimura.rokidpad` | **RokidPad**：メモ・文書を書く |
| `ember` | `com.toyamimura.rokidember` | **RokidEmber**：Emberのルームを読む・書く（[下記](#rokidember)） |
| `ime` | `com.toyamimura.rokid.ime` | 共通部品：ローマ字かな変換、かな漢字変換、辞書、入力欄エンジン |
| `wifihelper` | `com.toyamimura.rokidpad.wifi` | Wi-Fi補助（両アプリから使う） |

## できること

- 文字入力、カーソル移動、改行、削除
- ローマ字かな入力（英 / かな / カナ の3モード）
- オフラインのかな漢字変換（SKK辞書、約17.6万語、学習機能つき）
- メニューキーで操作が完結するメニュー
- 自動保存と、次回起動時の復元
- 「新しい文書」で白紙から書き始め、「文書一覧（履歴）」で過去の文書を開き直す・削除する
- アプリ内でBluetoothキーボードをペアリング
- Emberのbotとして投稿（Markdown対応、オフライン時は送信予約）

## 起動

Rokidのホームのスライドメニューに **RokidPad** が出ているので、そこから開く。

## 操作方法

### 外付けキーボード

| キー | 動き |
|---|---|
| 文字キー | 入力（かなモードではローマ字がかなになる） |
| Enter | 改行（変換中・未確定の文字があるときは確定） |
| BackSpace / Delete | 削除 |
| ← → ↑ ↓ / Home / End | カーソル移動 |
| **Menu（コンテキストメニュー）** | メニューを開く / 閉じる |
| かな・英数・変換・無変換・半角/全角 など | 入力モードを切り替える |
| Ctrl + Space / Alt + ` | 入力モードを切り替える |
| Ctrl + S | 保存 |
| Ctrl + = / Ctrl + ↑ | 文字を大きく |
| Ctrl + - / Ctrl + ↓ | 文字を小さく |

### かな漢字変換（入力モード「かな」のとき）

| キー | 動き |
|---|---|
| ローマ字で打つ | 下線つきの未確定ひらがなになる |
| **Space** | 変換開始（文節に区切られ、今の文節が反転表示） |
| Space / ↓ / Tab | 次の候補 |
| ↑ | 前の候補 |
| 1〜9 | 画面下の候補一覧から番号で選ぶ（選ぶと次の文節へ） |
| → / ← | 次の文節 / 前の文節へ |
| Shift + → / ← | 今の文節を1文字長く / 短くする |
| **Enter** | 全部確定 |
| Esc / BackSpace | 変換をやめてひらがなに戻す |
| そのまま次の文字を打つ | 自動で確定して続きを入力 |

- `-` → ー、`,` → 、、`.` → 。、`[` `]` → 「」、`/` → ・
- 「ん」は `nn` または `n'`（`konnichiha` → こんにちは）
- 2番目以降の候補を選んで確定すると、次からその候補が先頭に出る（学習）
- 未確定のときの Space は変換、何もないときの Space は全角スペース

### グラスのタッチパッド

| 操作 | 動き |
|---|---|
| 左右スワイプ | スクロール |
| タップ | なし（誤操作防止） |
| 上下スワイプ | なし（システムのAIアシスタントと重なるため） |
| ダブルタップ | 1回目は確認表示、2秒以内にもう1回で終了 |

### メニュー

Menuキーで開き、↑↓で選択、Enterで決定、Esc / Menuで閉じる。

| 項目 | 内容 |
|---|---|
| 入力モード | 英 → かな → カナ（メニューを開いたまま切り替え可） |
| 文字を大きく / 小さく | 16 / 20 / 26 |
| 保存 | 下書きを保存（自動保存もされる） |
| 新しい文書 | 今の文書を保存して白紙にする（前の文書は文書一覧に残る） |
| 文書一覧（履歴） | 過去の文書を開く・削除する（下記） |
| Emberに送信 | 今の文書をEmberに送る（必要ならWi-Fiを自動でオン→送信→オフ） |
| 未送信を送る（N件） | 送れずに残っているメモをまとめて送る |
| キーボードをつなぐ | アプリ内のペアリング画面を開く |

### 文書一覧（履歴）

| キー | 動き |
|---|---|
| ↑ ↓ | 選択 |
| Enter | 開く（今の文書は自動で保存される）。先頭の「＋ 新しい文書」で白紙から |
| Delete を2回 | 削除 |
| Esc / Menu | 閉じる |

● が付いているのが、いま開いている文書。

## キーボードを追加する

1. 新しいキーボードをペアリングモードにする
2. RokidPadのメニュー →「キーボードをつなぐ」
3. 一覧にキーボード名が出たら ↓ で選んで Enter（R で再検索、✓ = ペア済み）
4. 6桁の数字を求められたら、新しいキーボードでその数字を打って Enter
5. 「✓ ペアリング完了」が出たら Esc で戻る

Peaky 8-bit は、空いているBluetoothプロファイル（0xC1〜0xC5）を選んでからペアリングする。

> 注意：グラスは外付けキーボードをUS配列として扱う。JIS配列のキーボードでは記号の位置がずれることがある。

## Emberに送る

Emberのbot API（`POST /rooms/<ルームID>/<botキー>/messages`、`Content-Type: text/markdown`）を使う。

- 送信先URLは、グラスの `/sdcard/Android/data/com.toyamimura.rokidpad/files/ember.txt` の1行目に書く
  （botキーを含むので、このリポジトリには入れない）
- 設定方法（PCからケーブルで）:
  ```
  adb shell mkdir -p /sdcard/Android/data/com.toyamimura.rokidpad/files
  adb push ember.txt /sdcard/Android/data/com.toyamimura.rokidpad/files/ember.txt
  ```
- 本文はMarkdownとして表示される。改行はそのまま改行になる
- ネットにつながっていないときは「未送信」に入り、Wi-Fiにつながると自動で送られる
  （上の行に「未送信N」と表示される）

### Wi-Fiについて

グラスのWi-Fiは普段オフ（Hi Rokidが写真の取り込みなどで一時的にオンにするだけ）。そこで:

- **Wi-Fi補助アプリ（`wifihelper` モジュール、`com.toyamimura.rokidpad.wifi`）** を一緒に入れる。
  Android 10以降のアプリはWi-Fiを切り替えられないため、この補助アプリだけ targetSdk 28 で作ってある。
  同じ署名のアプリ（RokidPad）からしか呼べない（signature権限）。ホームにはアイコンが出ない
- 「Emberに送信」「未送信を送る」で、オフラインなら補助アプリがWi-Fiをオンにし、
  つながったら送信、終わったらオフに戻す（もともとオンだった場合はそのまま）。45秒つながらなければオフに戻す
- グラスが覚えているWi-Fi（自宅など）に自動でつながる。外ではスマホのテザリングをグラスに登録しておく:
  - Hi Rokid →デバイス情報 →「眼鏡Wi-Fiネットワーク」から
  - またはPCから（テザリングをオンにした状態で）:
    ```
    adb shell svc wifi enable
    adb shell cmd wifi connect-network "テザリング名" wpa2 "パスワード"
    ```
- PCから手動でオンにするなら `adb shell svc wifi enable`

## RokidEmber

Emberのルームをグラスで読み書きするアプリ。Rokidのスライドメニューの **RokidEmber** から開く。

- 開いている間はWi-Fiが要るので、オフなら補助アプリでオンにし、閉じるとオフに戻す
- ルームを開いている間は15秒ごとに新着を確認する
- RokidPadと同じbot（同じキー）で、botが参加しているルームならどこでも読み書きできる

### ルーム一覧

| 操作 | 動き |
|---|---|
| ↑ ↓（タッチパッドは左右スワイプ） | 選択 |
| Enter / →（タッチパッドはタップ） | ルームを開く |
| R / F5 | 更新（設定ファイルも読み直す） |
| タッチパッドのダブルタップ2回 | 終了 |

● が付いているルームは新着あり（前回開いたときより新しいメッセージがある）。

### ルームの中

| 操作 | 動き |
|---|---|
| 文字を打つ | 下の入力欄に入力（最初は「かな」モード。かな漢字変換の操作はRokidPadと同じ） |
| Enter | 送信（未確定・変換中の文字があるときは確定） |
| Shift + Enter | 改行 |
| ↑ ↓ / PageUp PageDown（タッチパッドは左右スワイプ） | スクロール |
| Esc / ← / Menu（入力欄が空のとき）、タッチパッドのダブルタップ | ルーム一覧に戻る |
| F5 | 読み直す |

### 設定ファイル

グラスの `/sdcard/Android/data/com.toyamimura.rokidember/files/` に置く（リポジトリには入れない）。

- `ember.txt`：RokidPadと同じ、botの投稿URL（サーバーとbotキーを取り出して使う）
- `rooms.txt`：一覧に出すルーム。`表示名<TAB>ルームID` を1行ずつ。並び順もこの順になる

```
adb shell mkdir -p /sdcard/Android/data/com.toyamimura.rokidember/files
adb push ember.txt /sdcard/Android/data/com.toyamimura.rokidember/files/ember.txt
adb push rooms.txt /sdcard/Android/data/com.toyamimura.rokidember/files/rooms.txt
```

ルームIDは、EmberのルームのURLの `/rooms/` の後ろの部分。

## 開発環境（Windows）

| もの | 場所 |
|---|---|
| JDK 17（Temurin、zip版） | `C:\Android\jdk17` |
| Android SDK（platforms/android-34、build-tools/34.0.0） | `C:\Android\Sdk` |
| Gradle 8.7 | `C:\Android\gradle-8.7` |
| ADB（winget の Google.PlatformTools） | PATHに登録済み |

### ビルドとインストール

グラスをケーブルでつないだ状態で:

```
powershell -ExecutionPolicy Bypass -File tools\build-install.ps1
```

辞書（`app/src/main/assets/skk.txt`）がなければ、`tools\convert-skk.ps1` が自動で作る。

### グラスとの接続

- 開発者ケーブル（5ピン、データ対応）が必要。付属の充電ケーブル（3ピン）ではADBが使えない
- Hi Rokid アプリ → グラスの歯車 → 開発者 →「グラス ADB デバッグ」をオンにする
- ビジネスPCのType-C（Thunderbolt）ポートでは認識されなかった。**USB-Aの変換アダプタ経由**なら動く
- `adb devices -l` で `model:RG_glasses` が出ればOK

### はまったところ

- 新しい `sdkmanager` は内部で `android.exe` を呼ぶが、Windowsのスマートアプリコントロールにブロックされる。
  プラットフォームとビルドツールは `dl.google.com/android/repository/` から直接ダウンロードして配置した
- グラスの画面はスリープしていると `screencap` が真っ黒になる。`adb shell input keyevent KEYCODE_WAKEUP` で起こす
- 開発用に `adb` でAndroidの設定画面を開いたままにすると、アプリ終了時にその画面が出てくる

## グラス情報

- Android 12（API 32）、YodaOS-Sprite、画面 480×640、密度 240dpi
- ホームは `com.rokid.os.sprite.launcher/.main.SpriteMainActivity`
- 標準のIMEは Rokid のリモート入力のみ（日本語IMEなし）→ かな漢字変換はアプリ内で実装

## ライセンス

- RokidPadのコード：[MIT License](LICENSE)
- かな漢字変換の辞書には [SKK-JISYO.L](https://github.com/skk-dev/dict)（GPL）を使っている。
  辞書ファイルはこのリポジトリに含めず、`tools/convert-skk.ps1` でダウンロード・変換して生成する
