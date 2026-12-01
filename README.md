# tokaProtect

保護規則與紀錄插件：以旗標設定世界、區域、領地的規則，並記錄方塊變更供查詢與還原。

## 主要功能

- **分層旗標**：世界、區域、領地各可設 `allow`、`deny`、`inherit`，越小的層級優先；加 `enforce` 後下層不能覆蓋。`/protect flags` 列出所有旗標。
- **飛行**：誰能飛由權限 `tokaprotect.fly` 決定（預設沒有人），哪裡能飛由 `fly` 旗標決定。領地擁有者站在自己領地內用 `/protect fly [on|off]` 切換；管理員鎖定時不能改。
- **紀錄與還原**：方塊變更、指令與告示牌文字的紀錄；方塊與物品可預覽後還原。

## 指令

| 指令 | 說明 | 權限 |
| --- | --- | --- |
| `/protect info`、`/protect flags` | 查看這裡的規則 | `tokaprotect.use` |
| `/protect fly [on\|off]` | 在自己的領地開關飛行 | `tokaprotect.use` |
| `/protect menu` | 保護視窗 | `tokaprotect.admin` |
| `/protect set`、`/protect show` | 設定與查看各層旗標 | `tokaprotect.admin` |
| `/protect log`、`/protect rollback` | 紀錄查詢與還原 | `tokaprotect.admin` |
| `/protect isolate` | 隔離玩家：他的動作不生效，只有自己看得到 | `tokaprotect.admin` |

## 設定 config.yml

- `mode`：`standby`、`minimal`、`full`。
- `features.*`：各功能可單獨關閉。
- `player.*`：死亡保留物品與經驗、掉落物直接進背包。
- `log.*`、`audit.*`、`rollback.*`：保留天數、筆數上限與還原限制。
- `isolation.*`：隔離時是否也擋聊天與指令。

## 紀錄範圍

放置、破壞、水桶、點火、爆炸之外，也記錄玩家引發的掉落、附著物脫落、門與床的另一半、液體沖毀、火燒、活塞、展示框取物、畫、盔甲座、船與礦車。
不記錄生物死亡；界伏盒內容、講台與唱片機內容、遠處紅石開關觸發的活塞不會還原。畫、盔甲座與展示框還原時，先前掉出的物品不會收回。

## 相依

tokaRegions、tokaLand 為選用（區域層與領地層）。建置：`build.ps1`。
