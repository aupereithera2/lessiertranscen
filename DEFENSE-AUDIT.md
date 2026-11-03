# 1.0.5 Entity/LivingEntity 防御对应

本版按最新要求，从 Secret 4.3 的 CivilizationSurvivalHooks、CivilizationSurvival.maintainOwner、AuthoritativeEntityTopology、SecretEntityHooks 和 SecretChunkMapBridge 中抽取玩家防御里适用于 Entity、LivingEntity 的行为，独立设计为 TranscenWard、TranscenAnchor、TranscenPresence、TranscenSight 和 MC coremod。未复制 TranscenMod 攻防，未接入原武器的全屏杀敌/持续死亡标记。

| 参考行为 | 对应实现 |
|---|---|
| Entity.getRemovalReason、isRemoved 的 owner 分支 | MC 基础方法入口 + 化身覆写；活体无原因且报告未移除 |
| Entity.hurt、LivingEntity.hurt 的 owner 保护 | 基础方法入口限制；只有化身自己的 hurt 窗口放行，保留用户要求后门 |
| LivingEntity.getHealth/getMaxHealth | 受保护的基础读取与独立真血；300 最大值 |
| LivingEntity.isAlive/isDeadOrDying | 基础读取保护；归零按用户要求允许死亡 |
| LivingEntity.die | 基础方法入口与实体覆写拒绝提前死亡；归零放行 |
| SynchedEntityData.get 的 health/effect color 分支 | 原版血量读取返回真血，效果色为 0；实际 hurt 结算窗口可读取原版结算值 |
| maintainOwner: revive、removalReason、isAddedToWorld | transcenRefresh 恢复生命周期字段 |
| maintainOwner: 普通血量及同步血量 | 原版字段恢复至剩余真血，保持用户血量后门；不会恢复至 300 |
| maintainOwner: deathTime、dead、invulnerableTime、hurtTime、hurtDuration、fallDistance | 存活时恢复相应状态；hurt 窗口临时放行伤害冷却，结束后继续保护 |
| maintainOwner: setInvulnerable、setInvisible、removeAllEffects、effect color | 无敌标志、可见状态、效果清理与色值维护 |
| AuthoritativeEntityTopology 的独立强引用与身份快照 | 所有已加入世界的化身按实例登记，捕获世界、ID、UUID 及存在的 parts；并支持多个化身 |
| 原始 byId/byUuid、knownUuids 修复 | 复制现有存储并恢复捕获身份，保留其他实体 |
| 更新列表与 iterated 修复 | 恢复 active；迭代期间维护对应快照；独立世界更新前后修复 |
| 区块分区存储修复 | 将实体恢复到当前位置的 EntitySection |
| ChunkMap 跟踪修复 | 恢复现有跟踪对象或重建，更新玩家跟踪 |
| 客户端 lookup、tick、section、parts 修复 | TranscenClientAnchor，仅客户端分支加载 |
| tick list remove/contains/forEach | MC 钩子防移除、活体 contains、按身份去重并保留被保护实体更新 |
| EntityLookup.remove | MC 入口拒绝活体化身的索引移除 |
| ChunkMap.removeEntity | MC 入口拒绝活体化身的跟踪移除 |
| PersistentEntitySectionManager.unloadEntity | MC 入口拒绝活体化身卸载；世界整体卸载释放登记 |
| 世界/管理器/getter/lookup 查询补回 | TranscenSight；ID、UUID 使用捕获身份；遍历、空间、类型、计数及中止规则保留 |
| 世界卸载的清理 | 释放两端登记、快照、查询关联、更新列表关联 |
| 20 血 SecretEntity 自身位置、AI、身份、角度、碰撞防御 | 保留 1.0.4 实现；自身移动与客户端插值走内部通道 |

明确的适配：参考武器玩家固定返回 20 血且伤害入口全部拒绝。本化身仍按用户要求允许 hurt 扣真血、归零后正常死亡与移除；火焰及本 mod 自身攻击被最新要求明确排除。修复在世界 START/END 与自身 tick 执行，不新增异步线程修改世界。

仅玩家才有的 Player/ServerPlayer/LocalPlayer 能力、饥饿、背包、玩家列表、游戏档案、死亡界面、鼠标、菜单不属于本次 Entity/LivingEntity 适配对象。客户端渲染中的死亡目标隐藏属于武器攻击分支，也不应用于其他生物。全局 Mixin 方法还原、外部事件派发接管和 JVMTI 不属于这里的实体防御入口，未恢复此前错误的全局拦截。

验证：5 项服务端 GameTest 全部通过。ownerStorage 测试确实直接删除原始索引、knownUuids、active、区块分区及跟踪对象，并修改 ID/UUID、死亡字段、移除原因与原版同步血量，再验证物理恢复、保留剩余真血、非虚基础 hurt 被拒、低层移除被拒以及自动恢复更新。selfSafetyAndAi 验证继承 Zombie、火焰免疫、普通铁傀儡/村民不被主动选中、攻击者被反击、自身近身/火球原版伤害/真实爆炸/闪电/冰及减速免疫，以及实际下载 Ogg 的注册与加载。

这不表示已在用户实际整合包测试，或承诺能抵抗任意原生内存篡改。
