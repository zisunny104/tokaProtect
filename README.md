# tokaProtect

Nukkit 的保護與紀錄插件：用旗標設定各世界、區域、領地的規則，記錄方塊與指令，發生破壞時可查詢與還原。

[English](#english)

## 安裝

1. 把插件 jar 放進伺服器的 `plugins` 資料夾，重新啟動伺服器。
2. 需要區域層或領地層時，另外安裝 tokaRegions、tokaLand。
3. 依需要修改 `plugins/tokaProtect/config.yml`，再執行 `/protect reload`。

## 開始使用

指令是 `/protect`，縮寫 `/ptc`。直接輸入顯示簡介與入口，管理員用 `/protect admin` 開啟保護視窗。完整用法輸入 `/protect help`。

### 玩家

| 指令 | 用途 |
| --- | --- |
| `/protect info` | 查看腳下的規則，以及由哪一層決定 |
| `/protect flags` | 列出所有旗標與預設值 |
| `/protect outline [on\|off]` | 走到區域、領地、子領地或設施裡面或旁邊時顯示外框（需 `tokaprotect.outline`，預設所有人；需要 BoundingBoxAPI）。同時最多幾個框依 BoundingBoxAPI 的設定 |
| `/protect fly [on\|off]` | 在自己的領地開關飛行（需 `tokaland.fly.claim`；管理員可用於任何領地） |

### 管理員

| 指令 | 用途 |
| --- | --- |
| `/protect admin` | 開啟保護視窗：旗標、紀錄、還原、說明 |
| `/protect set <world\|region\|claim> <目標> <旗標> <allow\|deny\|inherit> [enforce]` | 設定旗標 |
| `/protect show <world\|region\|claim> <目標>` | 查看某一層的設定 |
| `/protect status`、`/protect reload` | 查看運作狀態、重新讀取設定與語言 |
| `/protect reset <功能>` | 重新啟用因連續出錯而停用的功能 |
| `/protect log check` | 查詢模式：點方塊看它的歷史 |
| `/protect log here [半徑] [時間]` | 附近的方塊變更 |
| `/protect log player <玩家> [時間]` | 某位玩家的方塊變更 |
| `/protect log commands [玩家\|*] [時間]` | 指令與告示牌文字 |
| `/protect log stats` | 紀錄筆數與檔案大小 |
| `/protect rollback here [半徑] [時間]` | 預覽還原附近的變更 |
| `/protect rollback player <玩家> [時間]` | 預覽還原某人的變更 |
| `/protect rollback items <here [半徑]\|player <玩家>> [時間]` | 只還原容器物品 |
| `/protect rollback <confirm\|cancel>` | 執行或取消預覽 |
| `/protect isolate <玩家> [時間]`、`/protect unisolate <玩家>`、`/protect isolate list` | 隔離玩家：其操作不生效，僅本人畫面顯示成功；不填時間就到解除為止 |
| `/protect inv <玩家> [ender]` | 以箱子視窗查看背包、裝備、副手或終界箱；在線玩家可逐格移動物品，離線玩家唯讀 |

時間寫法如 `30m`、`2h`、`7d`。

隔離中的玩家每次上線，會通知線上具有 `tokaprotect.admin` 的其他管理員，並在後台記錄玩家名稱與 UUID。已到期或解除隔離者不通報，也不向一般玩家廣播。

## 常見操作

**設定規則**：世界、區域、領地各可設 `allow`、`deny`、`inherit`，範圍越小越優先。加上 `enforce` 後，下層不能覆蓋。

**開放飛行**：給玩家 `tokaland.fly` 權限（誰能飛），並在該處允許 `fly` 旗標（哪裡能飛）。世界與區域的旗標存在 tokaProtect；領地的開關存在 tokaLand，與 `/land fly` 是同一個。領地開關預設只有管理員能設定；要讓特定身分的領地擁有者自行開關，另外授予 `tokaland.fly.claim`。領地開關只在 `full` 模式生效。

**處理破壞**：用 `/protect log check` 找出是誰，再用 `/protect rollback player` 預覽，確認後執行。預覽之後又被改過的位置會略過。

## 權限

| 權限 | 內容 | 預設 |
| --- | --- | --- |
| `tokaprotect.use` | 查看規則 | 所有人 |
| `tokaprotect.outline` | 顯示保護區外框 | 所有人 |
| `tokaprotect.admin` | 管理旗標、紀錄、還原、隔離 | OP |
| `tokaland.fly` | 在允許處飛行 | 無 |
| `tokaland.fly.claim` | 開關自己領地的飛行 | OP |
| `tokaprotect.fly.bypass` | 不受飛行檢查 | OP |

OP 與 `toka.identity.admin` 也視為管理員。

## 紀錄範圍

- **會記錄**：放置、破壞、水桶、點火、爆炸，以及玩家引發的掉落、脫落、液體沖毀、火燒、活塞、展示框取物、畫、盔甲座、船與礦車；容器物品的存取。
- **省略**：刷石機這類液體反覆生成的方塊，同一格只記第一次生成；紅石元件與熔爐的亮滅切換。
- **不記錄**：生物死亡。
- **無法還原**：界伏盒、講台、唱片機的內容；遠處紅石開關觸發的活塞；畫、盔甲座、展示框先前掉出的物品不會收回。

## 設定

`config.yml` 內每一項都有註解，主要分為：運作模式 `mode`、各功能開關 `features`、玩家規則 `player`、紀錄保留 `log`／`items`／`audit`、還原上限 `rollback`、隔離 `isolation`、飛行 `flight`、外框 `outline`、連續出錯時自動停用 `breaker`、儲存 `storage`。

## 依賴

### 必要

| 項目 | 用途 |
| --- | --- |
| Nukkit | 伺服器核心 |

### 選用

| 項目 | 用途 |
| --- | --- |
| tokaDiscordLink | 訊息送到 Discord |
| tokaLand | 領地層旗標、領地飛行 |
| tokaRegions | 區域層旗標 |
| BoundingBoxAPI | 顯示保護區外框 |

jar 內已包含，不需另外安裝：tokaStorage、tokaI18n（GPL-3.0）、Gson、SnakeYAML、SQLite JDBC（Apache-2.0）、SLF4J（MIT）。

## 建置

需要 Maven 與 `pom.xml` 指定的 Java 版本。先把 Nukkit、tokaStorage、tokaI18n 安裝到本機 Maven 儲存庫，再執行 `build.ps1`。

## 授權

以 [GNU General Public License v3.0](LICENSE) 授權。

---

# English

Protection and logging for Nukkit: flags per world, region and claim, block and command logs, lookup and rollback.

Set `language: en-US` in `config.yml` for English in-game text.

Command `/protect` (alias `/ptc`); `/protect help` lists everything.

| Command | Purpose |
|---|---|
| `/protect info`, `flags`, `fly [on\|off]` | Rules here, flag list, flight in your own claim (needs `tokaland.fly.claim`; administrators in any claim) |
| `/protect outline [on\|off]` | Outlines of the regions and claims around you, following you (`tokaprotect.outline`, everyone by default; needs BoundingBoxAPI) |
| `/protect admin` | Management window |
| `/protect set <world\|region\|claim> <target> <flag> <allow\|deny\|inherit> [enforce]` | Set a flag; smaller scopes win unless a wider one is enforced |
| `/protect log check\|here\|player\|commands\|stats` | Lookup |
| `/protect rollback here\|player\|items`, then `confirm` or `cancel` | Preview, then roll back |
| `/protect isolate <player> [time]`, `/protect unisolate <player>` | Their actions have no effect, shown as success to them only; without a time until released |
| `/protect inv <player> [ender]` | Inventory, armour, off hand or ender chest as a chest window; items of an online player can be moved slot by slot, an offline player is read only |

| Permission | Default |
|---|---|
| `tokaprotect.use` | Everyone |
| `tokaprotect.outline` | Everyone |
| `tokaprotect.admin` | OP |
| `tokaland.fly` | None |
| `tokaland.fly.claim` | OP |
| `tokaprotect.fly.bypass` | OP |

Repeated cobblestone-generator blocks and redstone or furnace on/off switching are not logged.

## Dependencies

**Required**

| Item | Used for |
|---|---|
| Nukkit | Server core |

**Optional**

| Item | Used for |
|---|---|
| tokaDiscordLink | Messages to Discord |
| tokaLand | Claim flags and claim flight (the claim switch is stored there) |
| tokaRegions | Region flags |
| BoundingBoxAPI | Outlines of protected areas |

Bundled libraries are listed in the Chinese section above. Java version: see `pom.xml`. Build: `build.ps1`.

## License

[GNU General Public License v3.0](LICENSE). Copyright © zisunny104 and contributors.


## 指令入口

`/protect` 顯示插件簡介與可用入口，`/protect help` 查看完整指令說明。
`/protect admin` 開啟管理視窗，需具備對應管理權限。
後台使用文字指令；視窗需在遊戲內開啟。
