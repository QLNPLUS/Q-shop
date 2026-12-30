# P2-01｜QShop 2.2.0 服务端成交、报价、协议与存档合同

本文件只锁定行为，不改变成交、存档、协议或公开 API。比较依据为三个 2.2.0 发行标签及 P1 同源代码的对应边界；行号基于试验树已实测代码提交 573d25b96699f428326dc735c7c49dffe29979a5，P1 文档冻结点为 6aa9c980eae699f2e238eda4e278ef223e1700fc。各路径从平台目录的 src/main/java/com/qshop/ 起算。P0/P1 已有的证据与 P2 待执行的验收分开记载。首个改动若发现行为差异，先留金样、说明影响并停止切换，不在重构中补偿或纠正历史差异。

| 目标目录 | 发行标签 | Peeled SHA | JVM |
|---|---|---|---|
| platforms/forge-1.20.1 | v2.2.0-forge-1.20.1 | 66c7e2600abf6fc5e219e99a1a1df1769060c2b5 | 17 |
| platforms/neoforge-1.21.1 | v2.2.0-neoforge-1.21.1 | 371e499b01f9b112176bb75fad2011e82793237d | 21 |
| platforms/neoforge-26.1.2 | v2.2.0-neoforge-1.26.1.2 | f1c0cbd24e8a6e99fc6a8fc03ef395e39df0c9dc | 25 |

## 1. 成交入口与可观察顺序

| 边界 | Forge 1.20.1 | NeoForge 1.21.1 | NeoForge 26.1.2 |
|---|---:|---:|---:|
| GUI 请求解码、主线程与条目校验：net/TradePacket.java | 32–77 | 39–79 | 40–81 |
| GUI 预检查、报价及空间：trade/TradeService.java | 62–172 | 62–172 | 62–172 |
| GUI 支付、发放、计份、指令/回调和通知：同文件 | 174–305 | 174–305 | 174–304 |
| addon 准入、预检查及容量：同文件 | 418–522 | 418–522 | 417–521 |
| addon 支付、失败补偿、计份和结果：同文件 | 524–620 | 524–620 | 523–619 |
| 编辑权限与报价校验：net/EditShopPacket.java | 269–306 | 277 起 | 277 起 |
| 启动、钱包复制/同步、市场扫描：ForgeEvents.java | 34–111 | 26–86 | 26–86 |
| 生成客户端快照：shop/ShopManager.java | 430–510 | 430–510 | 430–510 |

1. **请求身份**：GUI 只发送商店、tab/entry 位置、请求份数、条目 UUID。服务端线程确认商店存在、位置有效且当前 UUID 匹配。位置过期提示刷新，不能借用 shops 的旧位置回退；不信任客户端价格、库存、余额。UUID 是条目标识，不是报价版本、锁价承诺或交易防重放 nonce。addon 用原有 shop/tab/entry 引用解析，旧重载及结果公开契约继续保留。
2. **准入及上限**：入口合并兼容格式解析出的物品和货币，保留实际资产匹配及同币种合并顺序；固定报价规则按未合并的原始条目判定，重复配置不能被合并成一个有效报价。先过当前 requirements、钱包和剩余额度，再发可取消的前置回调，然后由服务端捕获一次报价并按库存、余额裁剪；不要把报价/事件顺序交换。若报价仍在追赶，不结算。当前 requirements 可选依赖的回退和商店显示/执行检查各保留；编辑是创造模式且满足权限，Forge/Neo121 用 hasPermissions(2)，Neo26 用 COMMANDS_GAMEMASTER，不用客户端展示标志作为授权。任何新增权限行为单列改动并验证。
3. **GUI 与 addon 不能抹平**：GUI 请求份数小于 1 时原入口归一为 1；addon 返回 INVALID_ARGUMENT。GUI 物品输出不够空间时拒绝整笔（按现有 overflow 配置例外），addon 可按可用输出容量缩减至正的整份数，容量为零才 NO_SPACE。两边都能按库存/余额/额度部分成交；保留输出数量先按 long 检查再转换与各入口已有数量/溢出路径。主价格兼容首个非零付款总价、无付款则首个非零奖励总价；公开展示币种/单价仍按合并后的首个支付项或首个奖励项。addon 使用调用方 input/output IItemHandler，缺必需 handler 为 INVALID_ARGUMENT，拒绝任何含指令条目；保留 source/sourcePos、公开 QShopAddonApi 入口、TradeResult 的 SUCCESS、具体失败码/消息、请求/成交份数、总物品数和主报价总额。部分成交仍是 SUCCESS，不新增 PARTIAL 枚举。
4. **写入顺序**：按选定的同一报价快照计算所有支付和奖励总额，先扣支付货币，再扣支付物品，再发奖励物品和货币；成功后才写限购与市场份数。GUI 随后执行配置指令、postAfter，再发聊天反馈、钱包/成功包、刷新本人的店铺和其他人的全局报价。addon 不执行指令，按当前顺序全局刷新再 postAfter 并返回结果。物品数量、金额、回调/指令次数和占位符保持兼容：市场一笔配方只记 1 份，但旧事件 totalItems、结果和指令 %items% 不改成份数。指令条目按成交份数执行，其他条目的附带指令按既有规则执行；模板处理、静默选项和执行权限档位由平台保留。
5. **失败及不可逆边界**：拒绝、取消、空间不足等无新增成交量与限购量；不能承诺完全无世界变化，因为服务器报价/扫描独立推进市场周期。现行扣款/入库失败用余额恢复和库存逆操作补偿，校对诚实 handler 下的可补偿路径；第三方 handler 可拒绝补偿，货币事件/同步消息可能已经发出，外部回调/指令不可撤回。指令异常在扣付之后记录，不退回已成交交易。没有数据库式原子性或重启幂等，不改变成功提交后仅一次计份的边界。

拒绝理由按入口断言，不把两条路径改为相同提示：GUI 分别提示条件未满足、限购、行情同步、库存不足、余额不足、空间不足等；addon 分别保留 INVALID_ARGUMENT / SHOP_NOT_FOUND / TAB_NOT_FOUND / ENTRY_NOT_FOUND / UNSUPPORTED_ENTRY / REQUIREMENTS_NOT_MET / CANCELLED / LIMIT_REACHED / NOT_ENOUGH_ITEMS / NOT_ENOUGH_CURRENCY / NO_SPACE / FAILED。前置回调不得因影子比较重发。无新成功包，也不撤回原路径已观察到的外部事件。

实现定位补充：wallet/IWallet.java 是共同接口；wallet/WalletCapability.java:19–46（Forge）或 :13–23（Neo）归平台；api/QShopAddonApi.java:43–153 与 trade/ItemHelper.java:33/35 起含 MC/loader 类型。api/CurrencyService.java:255/257 起的钱包操作保留平台事件总线，Forge :423/430 与 Neo :425/432 的消息/事件不能用纯模型重发。

## 2. 纯报价与数值金样

- STEP、EXP、随机 V1 和 opt-in V2 都只允许规则选中的一侧、一种货币浮动。支付侧默认买入方向，奖励侧默认售出方向；保留明确的趋势覆盖。混合/币币条目不猜测模糊的 AUTO，无法唯一解析时当前成交使用固定价，不混入其它货币。Admin 编辑候选若开启了无效报价则拒绝。累计按实际配方份数，不乘每份堆叠数。
- STEP/EXP 使用同一持久初始累计成交量；RANDOM 使用同一即时市场起始倍率及固定方向。动态总额在汇总完才执行目标币种精度规则：动态整数币向上取整，两位等小数使用既有 HALF_UP；不浮动腿按 CurrencyMath.multiply，钱包另走既有归一化。浮动支付腿使用同一总额函数二分可负担份数；固定腿保留 CurrencyMath.maxAffordableUnits 以原单位价计算的旧行为，不用重构替换两者。不得在批量交易里逐份舍入或从显示价格反算余额。
- 请求级捕获由服务器适配器持有并只调用一次。捕获不是纯函数：可创建/加载/推进状态、写 dirty 标志，返回市场未就绪。纯模型只拿不可变的准备结果（已解析的选中腿、方向、起始成交量/倍率、定价参数值），既不改状态，也不能为了并行比较再捕获一次。现行适配器 Quote 仍带有 ShopEntry 和存档状态句柄，不把它直接暴露为新 DTO；外部回调重入若造成差异，应标记为行为差异并单列，不声称本阶段提供原子隔离。

现有冻结期望：common/src/test/fixtures/pricing-v2.2.0.jsonl，驱动 common/src/platformCompatTest/java/com/qshop/api/PricingGoldenFixtures.java，11 组场景 / 53 项观察。测试使用固定 seed/时钟和合成条目 ID，结果不记真实玩家 ID、进程 ID、地址、随机 UUID 或时间戳。对币额、分支、通知次序精确对照；内部倍率/偏移仅容许绝对误差 1e-12，不放宽结算舍入。

| 场景 | 从固定输入计算的合同值 |
|---|---|
| 基础 100，STEP 每 2 份幅度 10%，已有 1 份，再成交 3 份 | 买 320、卖 280；余额 319 可买 2，320 可买 3 |
| 基础 100，EXP 每份 10%，从 0 开始成交 3 | 买 331、卖 271；余额 330 可买 2，331 可买 3 |
| 基础 100，随机初始倍率 1，每 10 份即时影响 1%，成交 3 份 | 两位精度卖 299.70/买 300.30；整数精度卖 300/买 301；卖完下一倍率 .997 |
| 世界随机基准独立，金样固定 seeds 0..4 | 1.1150 → 1.1219 → 1.1362 → 0.9859 → 0.9673；不是成交偏移 |
| V2 仅延迟，默认参数 100 份、初始 1、背景无波动 | 买在 4 期到 1.08，卖在 4 期到 .92，逐期值按 JSONL；同桶不能重复吃队列头 |
| 合成真实客户端账本，单份 4 钻石，买: 100 coins + 3 points，V2 即时 +10% | 起始 1000 / 100；成交后 900 / 97，物品 +4，市场 +1 份，后一份 110 coins + 固定 3 points |
| 合成真实客户端账本，单份 8 橡木，价格 100 coins，即时 −10% | 支出 8 个物品、获得 100 coins、市场 1 份，随后报价 90；同商品的另一条独立不变 |
| 币币交换，单份付 100 coins、得 20 points，选 PAY coins | 只改变支付腿，下一份 110 coins / 固定 20 points；无物品不影响份数 |
| 不足/取消/过期/未就绪 | 基准余额与库存不因成交而变，无成功反馈/after、无成交累计；按既有入口记录失败码或提示。独立时钟刷新允许 |

## 3. 版本隔离的保存与市场生命周期

| 项目 | Forge 1.20.1 | NeoForge 1.21.1 | NeoForge 26.1.2 |
|---|---|---|---|
| 物品/匹配/指纹 | ItemStack NBT，ShopJson 旧 NBT；动态签名 :48 | Registry/组件补丁及空 CUSTOM_DATA 归一；签名 :51 | 相同类别组件接口但 Codec/NBT 与指纹字节仍按本版；签名 :52 |
| QShopSavedData.java | :19–44，旧 computeIfAbsent，qshop_data | :19–47，SavedData.Factory/HolderLookup，qshop_data | :22–62，SavedDataType/CompoundTag codec，qshop:qshop_data |
| 本版压缩存档观察路径 | world/data/qshop_data.dat | world/data/qshop_data.dat | world/dimensions/minecraft/overworld/data/qshop/qshop_data.dat |
| 玩家钱包 | Forge Capability/LazyOptional，attach/clone；登录重生同步 | Neo AttachmentType / copyOnDeath | Neo AttachmentType + WalletImpl.java:142 起 ValueInput/ValueOutput |
| 时钟 | DynamicPricingService.java:166 起，getDayTime；FML END | :177 起，getDayTime；Neo tick Post | :181 起 getOverworldClockTime；Neo tick Post |
| 捕获/定时扫描/记成交 | DynamicPricingService.java:116、247、387 | :127、258、398 | :131、262、402 |

- 世界持久化保留 global（限购 count:int/period:string）、dynamic_volumes（volume:long/period:string）、market_prices（V1 mult:double、bucket/epoch:long、history:DoubleTag 列表）、entry_markets_v2。玩家钱包保留 currencies、limits、dynamic_volumes；玩家额度、玩家范围的 STEP/EXP 落在钱包，不改成全服。不要互拷三个版本的世界目录或玩家附件。
- V2 保留长度前缀键、单条目稳定 UUID、rule:string、bucket/units:long、idle:int、base/offset:double、queue/history:DoubleTag 列表，bounded history 与定长队列；EntryMarkets.java:36–70 的数字标签检查、缺字段回退、异常值限界均由对应适配器维护。历史签名跟实际币腿/资产/方向和区间，不能在版本合并时重算已有签名或隐式清空队列。旧市场日历、旧 key 和 reset 标签（LimitReset.java:23–32）不能套 V2 新键。
- 服务器启动加载世界的 serverconfig/qshop/shops（根 config/qshop 是模板）；ShopManager.java:270–319 的 UUID 补齐只写必要字段，已存在的 UUID 和未知字段在这次迁移里保留。市场扫描每 100 个 server ticks；访问也可推进。每个 V2 条目单 tick 最多追赶 64 个相邻桶；完成才通知报价可用，反向或同桶不重放。真实间隔读取壁钟，游戏小时/天使用对应版本客户端可见世界时钟，都是原有取整及偏移；不能用运行时 tickCount 代替它们。平台只提供时钟与生命周期，纯引擎只做推进、释放和恢复。
- 复用 src/test/fixtures/legacy-persistence/manifest.json：旧数据同桶限购 7、累计 3,000,000,123、市场倍率 1.125；V2 填好非空队列后桶 107 倍率 1.289078945690609，推进 108 后 1.3223538982164642；同桶重载不能消耗尚待释放队列。P0 的合成内层 NBT 往返和已有实机交易不等于验证了真实专服保存重启，P2 另跑目标原生路径。

## 4. 运输协议与 UI 所有权

- 协议 6 保持。Forge net/QShopNetwork.java:19–25 用 SimpleChannel 与双向版本检查；两套 Neo :13–54 用 PayloadRegistrar 与有方向的 CustomPacketPayload，ItemStack 用 RegistryFriendlyByteBuf/OPTIONAL_STREAM_CODEC（各自 PacketCodecs.java），不更换加载器帧，不允许异加载器互联。Forge/Neo121 用 GuiGraphics，Neo26 用 GuiGraphicsExtractor；客户端只渲染 DTO、展示报价/可用性，不能决定成交总额。
- TradePacket body 金样应在三个目标分别编码解码：UTF（VarInt 长度）shopId → IntBE tabIndex → IntBE entryIndex → IntBE units → UTF entryUuid。示例使用 fixture / 2 / 3 / 1 / 00000000-0000-4000-8000-000000000204；前缀为十六进制 07 66 69 78 74 75 72 65 00 00 00 02 00 00 00 03 00 00 00 01 24，随后 36 字节合成 UUID ASCII。不比较 Forge/Neo 外层帧。这个金样的前缀是独立手算参考，还不是已执行的 wire 测试。
- ClientShopEntry.java:63/64 起的启用配置扩展同序：quoteSide、quoteCurrency、randomV2、referenceUnits（long）、maxPeriods（VarInt）、maxImpactPercent（double）、idleGrace（VarInt）、idleGainPercent、idleCapPercent、periodCapPercent、totalCapPercent（double）。客户端快照扩展后写动态份数 long、倍率 double、dynamicQuoteReady boolean、截断到 24 点的历史；编辑包复用配置扩展，不带行情状态。保留现有 max UTF、历史上限、无效数字解析和栈编解码差异；逐目标验证 OpenShop/EditShop 数据往返，协议 5 不接受协议 6 的新体。
- 网络/客户端负责人在 P2-05 独占传输、Screen、管理员行为与 UI 回归。服务端适配器将可验证的纯 EntryKey/报价快照转为每版包结构，平台 KubeJS/FTB/GameStages 状态分为「无依赖／已装确切版本／未测或不支持」，不得假定每目标支持一样。P2-01 未改运输协议、游戏权限和 GUI。

## 5. 落地顺序与硬门槛

| 工作项（前置） | 所有权/动作 | 停止或通过条件 |
|---|---|---|
| P2-01（P1） | 服务端负责人锁本合同；QA 固定发行 SHA、已有金样和新增场景编号 | 不写生产逻辑；已观察和待执行分列 |
| P2-02（-01） | 核心负责人在 common 引入纯 EntryKey / PriceSnapshot / TradeRequest / Quote / TradePlan；TradeRequest 记录 EntryKey(shopId, entryUuid)、原请求、剩余额度和库存上界；PriceSnapshot 防御性拷贝配置。assess 只取适配器准备的冻结行情、已归一余额、币种精度及有序奖励；finish 使用适配器给出的 OutputAllowance（GUI 要求全放下／addon 可部分、带上限）生成有序不可变总额、实际份数及纯失败原因 | Java 17 无 Minecraft 依赖，纯代数/失败优先级与三目标旧路径并行比较；旧路径独占所有写入，影子不得触发任何回调、发包或再读取活市场 |
| P2-03（-02 同值） | 服务端 owner 保留现有 MC/loader 执行桥，分目标迁移 GUI 与 addon；从老报价状态句柄提交一次真实成交，保留 before/after、结果码、补偿和通知 | 成功/部分/失败、不同钱包精度、无空间与 handler 拒绝、指令失败等同值。失败时先关新路径或回退独立提交，不双写 |
| P2-04（-03） | 持久化负责人先验内存快照再接原版存档和时钟；不改变写键/存档 wrapper | 旧 tag 片段原版读/写/重载，压缩 native 文件重启，非空队列、同桶、倒钟、跳过 64 界限和再追赶都比对 |
| P2-05（-03，经 -04/平台对照） | 网络/UI owner 复用只读模型并保留原协议编解码 | 三目标固定包样及 OpenShop/EditShop 往返；同加载器客户端实际交易；普通与管理员权限、过期位置、旧协议、26 矩阵/缩放/tooltip |
| P2-06（-03/-04/-05） | QA 同一 SHA 用三个 wrapper check build，匹配 JDK；隔离真实客户端和同版专服，验证成交/拒绝/保存→重启→继续时钟 | 两入口至少一成一拒、确认物品和各币扣付、份数、非浮动腿、独立条目及事件顺序，结果和增量可追溯；不把历史 P1 GUI 或纯 NBT 运行当本次正式专服证据 |

**尚未执行的专服门槛**：现有测试目录没有可归因的 Minecraft 专用服务器 EULA 同意记录。没有授权前不创建、复制或自动接受同意文件。需要用户明确确认：「我已阅读并同意 Minecraft EULA，并授权你只在本次隔离测试专服写入 eula=true、启动测试并在验证后关闭。」只有同意测试运行而没有明确同意协议，不满足前置；也可由用户亲自接受测试实例的协议后再继续。等待期间可以继续纯模型、合成持久层和单机集成测试，但不以这些证据替代专服连接与重启验证。获准后只在回环、隔离配置和合成数据上测试，并干净关闭测试进程。

每个提交可独立回退，先撤共享调用并回到原适配器，旧分支、已发布标签和原发布 workflow 不动。任何权责、协议或物理存档改变单开批准；不能靠清理真实存档或删掉失败用例过门。发现工具、依赖或运行条件缺失时明确记录阻塞，不以构建成功冒充进服、成交或重启。
