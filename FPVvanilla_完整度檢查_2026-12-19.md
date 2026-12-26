# FPVvanilla 完整度檢查報告

日期：2026-12-19。範圍：目前工作區原始碼、Blockbench addon、建置產物，以及正式伺服器上的 JAR／models／generated_pack（唯讀比對）。本輪未啟動伺服器或遊戲、未改寫任何來源模型或伺服器檔案。

> 後續更新：同日已另依指示補上左臂自訂動畫、手臂存在判定（刪掉左手即隱藏）與 addon 96 動畫上限，詳見 [EDITING_LOG_2026-12-19.md](EDITING_LOG_2026-12-19.md)。以下第 3、5 節關於「左臂不可動畫化」「addon 上限 3」為修正前狀態，保留作檢查紀錄；其餘仍待處理。

## 1. 整體結論

核心管線（匯出 → 編譯 → 資源包 → 伺服器 rig → Shader 渲染）已成形且彼此同步；自動化測試全數通過。主要缺口集中在「姿勢（pose）」：目前只有「站姿 idle＋主手揮擊 attack1／attack2」，沒有姿勢動畫的狀態機、自動選播、素材或左臂軌道，且 addon 仍卡在每個模型最多 3 個動畫，會直接擋住新增蹲下／游泳等姿勢動畫。

| 面向 | 狀態 | 說明 |
|---|---|---|
| 建置與測試 | 可用 | Java 25／Paper 26.3；63 個 Java 測試全過（含 2 個真實模型整合）；addon 測試通過 |
| 伺服器部署同步 | 同步 | 正式伺服器 JAR 與 `build/libs` SHA-256 相同；generated_pack 的 4 個 Shader 與 repo 相同；已編譯 4 個動畫 |
| 自訂武器座標／姿勢過渡 | 大致完整 | 頂點資料貼圖脫離 `Position`；相機眼高濾波＋Display 插值；一般主手物品仍走舊 Position 路徑 |
| 姿勢動畫（sneak／swim／sprint／use…） | 缺 | 無自動選播、無姿勢素材、左臂不可動畫化、addon 上限 3 動畫 |
| 模型／動畫資料 | 部分 | `FPVmodel.fpvmc` 仍是 v3 舊格式（曲線已遺失）；`FPVmodelA` 為 v4 取樣版但沒有 idle |
| Blockbench 匯入 | 不完整（既有決策） | 只重建 from／to，未複製 faces／UV／材質／旋轉／inflate |
| 通用 BB 功能 | 部分 | 單材質、單軸方塊旋轉、ZYX、camera 須為原點、無 scale／Molang／step／hold／多層階層 |

## 2. 本輪實際驗證

- Java：`gradle test --offline --rerun-tasks`（JDK 25、Gradle 9.9.0）→ BUILD SUCCESSFUL。**63 tests、0 failures／errors／skipped**（設定 `FPV_TEST_MODEL`、`FPV_TEST_MODEL_A` 指向正式伺服器兩份 fpvmc 後，兩個整合測試亦執行通過）。未設定環境變數時該 2 項會被略過，其餘 61 項通過。
- Addon：`node tests/blockbench-export.test.cjs FPVmodel.bbmodel` → PASS（樞紐、v4 metadata、原生取樣、時間／context 還原、拒絕不支援參數、真實 BBMODEL 19 方塊幾何）。
- 伺服器唯讀比對：
  - `FPVvanilla-1.0.0-SNAPSHOT.jar` 與 `build/libs` 同 hash（`a183ab36f0b9…`）。
  - `generated_pack` 內 `entity.vsh`／`item.vsh`／`fpv_common.glsl`／`fpv_vertices.glsl` 與 repo 同 hash；`fpv_anims.glsl` 已含 `fpvmodel:attack1=1`、`attack2=2`、`idle=3`、`fpvmodela:attack1=4`。
  - 資料貼圖 230 張（兩模型各 114 面＋2 張原圖）。
- 未驗證：GPU Shader 編譯、遊戲內逐幀畫面、網路封包時序、姿勢切換的實際觀感。以上仍是契約／數學／來源測試。

## 3. 姿勢（pose）完整度

### 已具備

1. **姿勢造成的高度變化**：`CameraEyeHeight` 以 26.3 的 0.5/tick 規則估計眼高，`DisplayBone.syncFrame()` 以 `estimatedEyeHeight − player.getHeight()` 補正乘客掛點；身高改變當 tick 立即校正、眼高收斂以 1 tick 插值。站立／蹲下／游泳／滑翔／縮放玩家皆有測試。
2. **自訂武器幾何與姿勢脫鉤**：`VertexTextureCompiler` 把每面局部頂點與原 UV 差值寫進資料貼圖，`item.vsh` 直接由 `localVertex / fit_scale` 套骨骼矩陣，不再使用相機相對 `Position`；姿勢過渡的殘餘位移不會再被放大成模型位移。
3. **手臂辨識距離**已由 0.5 放寬至 2.5 格，涵蓋站姿→游泳 1.22 格眼高差，且仍保留傳輸原點、亮度 payload、bone、UV 檢查。
4. **缺少姿勢動畫時的基本顯示**：沒有 SWIM／SNEAK 軌道時仍走 idle／揮擊，不會因缺動畫而消失。

### 缺少／不完整

| 項目 | 現況與影響 | 位置 |
|---|---|---|
| 姿勢動畫狀態機 | `tick()` 完全沒有讀 `isSneaking()`／`isSwimming()`／`isSprinting()`／`isGliding()`／`isUsingItem()`，也沒有對應事件；姿勢只影響相機高度，不會切換動畫 | `PlayerFPVRig.java:216-302`、`FPVRigManager.java` |
| 姿勢動畫素材 | 兩個模型只有 `attack1`／`attack2`／`idle`；沒有蹲下、游泳、衝刺、拉弓、吃東西、望遠鏡、滑翔、騎乘等姿勢 | `models/*.fpvmc` |
| addon 動畫上限 | addon 仍寫死 `anims.length > 3` 就拒絕匯出（訊息還寫「整個 pack」），但 Java 已支援 96 個；等於每個模型只能 idle＋attack1＋attack2，無法再加姿勢動畫 | `blockbench/fpv_vanilla.js:174` |
| 左臂自訂姿勢 | addon 只允許 `right_arm` 與武器群組；編譯器對 `left_arm` 軌道直接拒絕，dispatcher 對 bone 1／4 回傳 false；左臂永遠只有原版程序揮擊 | `fpv_vanilla.js:230`、`FpvMcCompiler.java:320,362` |
| 姿勢動畫切換過渡 | 切換是離散的：開始相位以 `blockLight` 編碼、精度 100 ms；沒有 crossfade／blend，也沒有「進入姿勢／離開姿勢」的過渡狀態 | `fpv_common.glsl:62-76`、`PlayerFPVRig.java:249-263` |
| 動畫長度 | 單段最長 1.2 秒（addon、Java、Shader 三端一致限制）；長姿勢循環（如慢速游泳）需拆段或壓縮 | `AnimationEngine.java:38`、`fpv_vanilla.js:223` |
| `FPVmodelA` 沒有 idle | 只有 `attack1`，待機／stop 會停在 `attack1` 第 0 幀（`elapsed=0`）；`/fpv display` 訊息仍固定顯示「(idle loop)」，與實際不符 | `FPVmodelA.fpvmc`、`PlayerFPVRig.java:276-280`、`FPVCommand.java:64` |
| `FPVmodel` 的 idle 長度 0 | 可靜態展示，但沒有呼吸／待機動態；Shader 支援 loop 動畫，屬素材未作者化 | `FPVmodel.fpvmc` |
| 攻擊觸發不看姿勢 | 任何 `PlayerAnimationEvent` 主手揮動都播 attack1／attack2，沒有蹲下攻擊、衝刺攻擊、使用物品時的區分；`alternateAttackToggle` 換模型也不重設 | `PlayerFPVRig.java:161-180` |
| 一般主手物品 | 非自訂模型的一般物品仍由 `fpv_transform_to_camera` 的 `Position / 0.5` 路徑還原，姿勢過渡殘差仍可能造成偏移（只有自訂主手武器改用資料貼圖） | `fpv_common.glsl:242-262` |
| 副手 | 先前依需求刻意移除，`setItemModel` 只處理 `HAND`；不列為缺陷，但代表左／副手姿勢（雙持、盾牌、副手游泳划水）無法呈現 | `PlayerFPVRig.java:198-206` |

> 重點：目前「姿勢」只做到**姿勢改變時的幾何／相機補償**，還沒有做到**姿勢動畫**。若要加蹲下／游泳動畫，第一步是放寬 addon 的 3 動畫上限，第二步是決定姿勢選播規則（事件或每 tick 狀態判定）與左臂是否納入。

## 4. 模型與動畫資料完整度

- **`FPVmodel.fpvmc` 仍是 format v3**：`attack1`／`attack2` 每軌只有 4 個關鍵影格，編譯後每個動畫僅 6 段線性插值；原始 bbmodel 的 Bezier／Catmull-Rom 曲線仍遺失。需在 Blockbench 載入目前 addon 重新匯出 v4（會烘焙成約 97 個取樣點，如 `FPVmodelA` 的 192 段）。
- **`FPVmodelA.fpvmc` 是 v4**：97 個取樣點、`fit_scale=0.746875`、只有 `attack1`。
- **Blockbench 匯入**：`importItemIntoRig` 仍未複製 faces／UV／材質／方塊旋轉／inflate，也不還原 outliner；既有決策暫不處理，但屬功能缺口。
- **通用 BB 限制**：多材質、UV 超出 0..16、單軸 0／±22.5／±45 以外的方塊旋轉、非 ZYX、非零 camera、scale、Molang／非數值、step／pre-post、hold、global rotation、多層武器階層、`left_arm` 軌道、自訂手臂網格（Shader 固定 4×12×4）皆不支援；多數已改為明確拒絕而非靜默錯誤。
- **模型 ID**：以檔名（去副檔名、sanitize）為準，內部 `name` 可重複；正規化後撞名會整批拒絕。若外部模型檔名與原內部名稱不同，指令／API key 會跟著改。

## 5. 外掛系統完整度

| 項目 | 狀態 |
|---|---|
| 指令 | `toggle`／`display`／`play`／`stop`／`reload`；無 `list`、無姿勢指令、無 `display` 的「實際有無 idle」提示 |
| 動畫容量 | 96 個自訂動畫（32 bank × 3 slot）；bank 0 的 ID 1..3 與舊版相容；跨 bank 切換不插值 |
| 動畫播放 | 自訂動畫可 loop；`stopAnimation()` 會清計數並回 rest；idle 自動循環僅限「預設動畫為 idle、有 loop、長度 > 0」 |
| 生命週期 | 換世界／重生會重建 bones；**登出即移除 rig，重新登入後 FPV 模式與展示模型不保存**，需重新 `/fpv toggle`／`display` |
| 資源包派送 | 只輸出到 `output-dir` 或合併到 `merge-dir`，不主動推送給客戶端；需外部（如 ResourcePackManager）配合 |
| `/fpv reload` | 只重編模型與換註冊表，不重新載入 JAR；更新 Java 端仍需重啟 |
| 副手 | 刻意移除，維持現況 |
| 舊 Java 動畫 API | `FPVAnimation`／`FPVPose`／`ProceduralMotion`／`AnimationEngine.evaluatePose` 仍在但不再渲染；`registerAnimation` 明確丟出例外；`/fpv play` 不再接受 `inspect` |
| 狀態清潔 | 編譯備份 `.previous-*` 與失敗殘留 `.fpv-compile-*` 不自動清理（正式伺服器已累積多個） |
| 安全／隔離 | 傳輸原點＋亮度 payload 可擋一般自然光與附近怪物物品，但不是 UUID 身分驗證；刻意送到相同座標區仍可能碰撞 |

## 6. 尚未驗證／已知風險

1. 無 GPU Shader 編譯與遊戲內畫面驗證；`pack.mcmeta` 的 `pack_format 97／min 65／max 99` 相容性未實測。
2. 姿勢切換的頓挫只做了伺服器端濾波與 1 tick 插值；伺服器估計眼高與客戶端相機、封包延遲、乘客／Display 插值、partial tick 仍可能有短暫偏移。
3. 傳輸原點 `(4096+bank×16, 4096, 4096)` 有 float 精度成本；極小 `fit_scale` 會放大誤差（現有測試誤差 < 0.006 格）。
4. 資料貼圖依賴 atlas 保留 sprite 原生像素與 lod 0；外部材質縮放、mipmap 設定、替換模型／Shader 的模組未驗證。
5. 無 Gradle wrapper；需本機 Gradle 9.9.0 與 JDK 25 才能重現建置。

## 7. 建議優先順序（若要補姿勢）

1. 放寬 addon 的 `anims.length > 3` 限制至與 Java 一致（或至少允許每模型多個姿勢動畫），同步更新 addon 測試。
2. 重新以現行 addon 匯出 `FPVmodel.bbmodel` 取得 v4 曲線取樣版；替 `FPVmodelA` 補一個 idle（或明確接受停在 attack1 第 0 幀）。
3. 定義姿勢選播：事件（蹲下／游泳／衝刺）或每 tick 狀態判定，優先 `idle ↔ sneak ↔ swim`；缺素材時回 idle。
4. 決定是否開放 `left_arm` 軌道與其 Shader 矩陣；否則游泳等雙臂姿勢只能做右手。
5. 再處理姿勢切換過渡（blend 或至少縮短相位量化誤差）與一般主手物品的 Position 路徑。
6. 其後才是匯入功能、多材質、scale／Molang、資源包自動派送與登入狀態保存。
