# Fabric 26.1.2 · B3 原生联合验收

在 B1 核心 checkpoint `8ddc69ecc7a184bd1aa333abdd8d2ab42ffeaa7f` 上，仅为新目标接入可选 FTB/JEI。Loader 0.20.1、Fabric API 0.155.3+26.1.2、Java 25.0.4.1；不要求可选模组。不推出正式发布，不允许跨目标档案转换。

| 精确本地包 | SHA-256 |
| --- | --- |
| QShop 2.3.0 | c6f2cc98ee0656ec7da25dd94979f609274c98d0b34cb2aec1e81a0d947f8f4d |
| Sell Box 2.1.0 | 5bac410981026154cfd4411186cd0d8ef12a8851d0a6f100203f811838ed0bff |
| Requester 2.1.0 | de0912637e41e8978213c6a0f86c722583b36ee9ac29d8a8a8ce7e41e73dff89 |

- 实际同一三件套专服五种组合都正常启动、列出真实商店、放置两个原生交易箱：无可选、仅 FTB、仅 JEI、仅 Jade、全装。FTB Quests 26.1.2.10 / Library 26.1.2.12 / Teams 26.1.2.5，JEI 29.54.0.123 / MezzConfig 0.6.10，Jade 26.1.2+fabric。
- 同套专服＋真实客户端：FTB 提交 7、领取 13，50→43→56；重复提交/领取不变。任务未完成时，Requester 原料保留、无付款/出货、JEI 不列受限项。原生打勾后，在线及真实离线各一笔 10 Coins，两枚带组件绿宝石，余额 36。
- 真实撤销任务后，JEI 移除该项，离线 Requester 没有消费下一份原料或多发物；真实点 JEI Open in QShop 跳到普通条目确认页，放弃没扣款。离线漏斗投入 3 铜、每铜 7，Sell Box 结算一次。真实同世界重启重登核对 57、两枚带组件输出、保留原料、同一目标 UUID、Sell Box 无重放。
- 19 个扩展 API/钱包/TradeService/原生 picker 和包类与 B1 字节一致，不需改变两款 B2 运行时契约。没改其他五目标和 Java 17 共用输入；B 阶段重跑纯 Java 17 170/36350/143/78/87 项通过。
- 验收不包含正式低版本 Loader、未验证的可选版本、新目标 KubeJS、跨版本旧档、任何崩溃级跨库原子性保证。所有测试在合成隔离世界，结束时关闭本轮进程。
