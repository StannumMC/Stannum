<div align="center">

<img src=".github/assets/stannum.svg" alt="Stannum" width="96" height="96">

# Stannum

Forge 与 NeoForge 性能优化模组

![Minecraft 1.20.1 / 1.21.1](https://img.shields.io/badge/Minecraft-1.20.1%20%7C%201.21.1-62b47a)
![Forge 47.x](https://img.shields.io/badge/Forge-47.x-dfa86a)
![NeoForge 21.1](https://img.shields.io/badge/NeoForge-21.1-f16436)
![Java 17 / 21](https://img.shields.io/badge/Java-17%20%7C%2021-437291)

[下载 Stannum](https://github.com/StannumMC/Stannum/releases) · [问题反馈](https://github.com/StannumMC/Stannum/issues) · [许可协议](LICENSE_CN)

</div>

## 项目说明

**Stannum 是一款 100% 由 AI 编写的 Minecraft 性能优化模组。** 如果你是从群里那句「又有人用rust重写mc了」点进来的，恭喜你，你已经独立完成了本项目的技术选型。

### 论 Rust 对 Java 的威慑作用及其在 Minecraft 中的应用

*[跳过学术交流](#优化范围)*

我一直认为 Java 不适合写 Minecraft。作为一个 Minecraft 模组的作者，我本人在整个开发过程中也确实做到了没写过一行 Java。如果你打算截一段本项目的源码发到群里，说一看就知道作者[根本不会写 Java](https://docs.oracle.com/javase/tutorial/getStarted/cupojava/win32.html)，这个结论我是认可的。我比较好奇的是你怎么从一段我没写过的代码里看出来的。

至于为什么要用 AI 写，买了 LLM 订阅，不用那不白买了吗？

刚开始每次快到额度重置的日子，我一看还剩这么多，就把项目扔给它，问「还有哪儿能优化的，全部找出来」。你可能要问了，既然每个月都得专门找点事给它干，那你[下个月别续了](https://help.openai.com/en/articles/7232927-how-do-i-cancel-my-chatgpt-subscription)不就行了？

你自己点开 [src](src/main/java) 看看，这么大个项目我他妈[一个人怎么维护得过来](https://chatgpt.com/pricing/)？

言归正传。我在开发 Stannum 的过程中解决了一个困扰 JVM 几十年的问题。

HotSpot 要知道哪几段代码跑得最频繁，得先把程序跑起来，收集一段时间的运行时信息，再由 JIT 编译器对热点代码进行优化。落实到我这里，就是它得等我把那两百多个模组加载完，进存档，开光影，跑上一阵子，才能知道开了光影以后到底卡在哪儿。

我在双击启动器之前就知道了。[卡在 Java](https://www.java.com/zh-CN/download/help/uninstall_java.html)。

有人问，具体是 Java 里的哪一个方法呢？

所以我给 AI 发的是「**全部**用 Rust 重写一下」。

**那你为什么不干脆用 Rust 把整个 Minecraft 重写了？**

已经有人写了，叫 [Horizon](https://github.com/horizon-rust/horizon)。

我看 cubk 骂 Horizon 的时候还挺乐的。心想幸亏我有先见之明，我又没拿 Rust 重写 Minecraft，我就拿 Rust 重写了点 Minecraft 里的东西。

笑到一半感觉刚才这句话好像在哪儿看过，滚回去看了一眼标题。

[《别他妈使用 Rust 重写 Minecraft 的东西了》](https://cubk.cn/articles/stop-rewriting-minecraft-stuff-with-llm)

论兼容性我确实不如 cubk。我写了几百个 Mixin 才兼容了几十个模组，他在 Minecraft 后面加了三个字，就把我这个全文连名字都没出现过的模组也给兼容了。

那既然横竖都在他的兼容范围内，为什么不干脆把剩下的也重写了？

我算过工期。把「用 Rust 重写 Minecraft」这几个字发给 AI 大概需要五秒钟。剩下的时间主要用来挨个跑到两百多个模组的 GitHub 底下，[用英语](https://translate.google.com/?sl=zh-CN&tl=en&text=%E6%82%A8%E5%A5%BD%EF%BC%8C%E7%94%B1%E4%BA%8E%E6%88%91%E4%B8%AA%E4%BA%BA%E7%9A%84%E5%8E%9F%E5%9B%A0%EF%BC%8C%E6%82%A8%E9%9C%80%E8%A6%81%E5%AD%A6%E4%B9%A0%20Rust%E3%80%82%E8%AF%B7%E9%97%AE%E4%BB%8A%E5%A4%A9%E8%83%BD%E5%AD%A6%E5%AE%8C%E5%90%97%EF%BC%9F%E6%88%91%E6%99%9A%E4%B8%8A%E6%83%B3%E7%8E%A9%E3%80%82&op=translate)向各位作者解释我是谁，以及为什么我昨晚睡觉前做的一个决定，导致他今天早上起来要[学 Rust](https://doc.rust-lang.org/book/)。

而且有些模组对兼容性的要求已经到了我个人认为有点不讲道理的地步。

比方说我把地形生成用 Rust 重写了。你拿同一个种子进去，山还在原来的位置，河还在原来的位置，连你家门口那块不知道为什么浮在天上的石头都还浮在天上。有个模组进来以后看都不看一眼，张嘴就问我，`ImprovedNoise` 的 `m_75327_` 里面怎么没调 `m_164317_` 了？

我他妈连那块石头都给你摆回去了，你管我调的谁？

后来我去看了一眼[这个模组的源码](src/main/java/io/github/stannummc/stannum/mixin/vanilla/ImprovedNoisePermutationMixin.java#L32)。

考虑到我跟[这个模组的作者](https://github.com/Admilkk)比较熟，我决定先拿他试试，问他有没有兴趣给我即将推出的 Rust 版 Minecraft 做个适配。

在认真评估了把 Stannum 移植到一个我还没开始写的模组加载器上所需的工作量，以及该平台目前[唯一一名潜在用户](https://github.com/Admilkk)已经明确表示除非另外两百多个模组也一起移植过来否则他根本就不会玩的实际情况以后，我代表 Stannum 拒绝了[我自己](https://github.com/Admilkk)的请求。

这就是为什么我们最终决定直接采用 Mojang 提供的 Java 版 Minecraft 来兼容 Java 版 Minecraft。这套[兼容层](https://www.minecraft.net/zh-hans/store/minecraft-java-bedrock-edition-pc)现在已经相当成熟，甚至可以脱离本项目独立运行。

那 Rust 写哪儿了？

[这儿](https://github.com/StannumMC/Velox/tree/cbe18d2e271f206c4169a8c39c2af6f94ade7c49/src)。七千多行。地形噪声采样、实体顶点变换、半透明面排序都有。Windows 编译出来叫 `velox.dll`，Linux 编译出来叫 `libvelox.so`，都在你下载的那个 JAR 里。

我特意去看了一眼 Rust 写的[半透明面排序函数](https://github.com/StannumMC/Velox/blob/cbe18d2e271f206c4169a8c39c2af6f94ade7c49/src/lib.rs#L867)，它叫

```rust
Java_io_github_stannummc_stannum_natives_NativeKernels_sortQuadsDirect
```

我又看了一下剩下的二十六个 JNI 入口，发现无一例外，全部姓 Java。

你先别急着跟我解释 JNI 的命名规范。我现在就想请教一下，一段代码，Rust 写的，Rust 编译的，活也是 Rust 干的，干完了把结果交给 Java，名字开头写的是 Java，进了游戏按 F3 右上角写的还是 Java。请问这种让别人把活全干完了，自己[在最显眼的地方署个名](https://github.com/StannumMC/Stannum/blame/main/README.md#L83)的行为，放在你们开发者圈子里一般叫什么？

算了，刚想起来这是我的仓库。

更过分的是，GitHub 甚至只统计 Rust 自己写了多少代码，完全不考虑剩下那些 Java 是在什么样的压力下写好的。

就拿 [Oculus 的阴影剔除](src/main/java/io/github/stannummc/stannum/mixin/oculus/ShadowPlaneOrderMixin.java#L15) 来说。原来判断一个包围盒在不在阴影视锥外面，要从第一个平面开始挨个测。假如刚才测到第六个才把它剔除，紧挨着它的下一个包围盒很可能也在这个平面外面。Stannum 记住了上一次的下标，下次先测第六个。猜对了，一次就够了。

你点进去一看，发现我他妈就用 Java 写了个 `int`。这跟 Rust 有半毛钱关系？

我就问你，我没提 Rust 之前，它怎么连个下标都记不住？

现在这个方法因为表现良好得以继续留在 [Java](src/main/java) 里，省下来的五次判断全算在了 Java 头上。有人建议我做个控制变量实验，把 Rust 从项目里删干净，看看剩下的 Java 跑起来是不是一样快。

你删得掉 Rust，你能让那个 `int` 把刚才的事忘了吗？

这也是为什么我们必须真写七千多行 Rust。你光在群里说「再卡我就给你重写了」，然后往 JAR 里塞个空文件，打算吓唬谁？Java 是会[反射](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/lang/reflect/package-summary.html)的。

至于哪些方法确实有必要走一趟 JNI，本项目实行严格的双盲评审。我开两个新对话，一个问「这么多顶点放在 Java 里一个一个算，你就没想过用 Rust 批量处理吗」，另一个问「就这么几个顶点你还专门走一趟 JNI，你是不是有病」。两个 AI 互相看不到对方的回答，两个回答我也都看不懂，故称双盲。

两位审稿人一致认为我说得对。

如果你在自己的整合包里测出了不同的结果，欢迎带上复现步骤和性能数据，提交 [建议用 Java 重写 Rust](https://github.com/StannumMC/Stannum/issues/new?template=performance.yml&title=%E5%BB%BA%E8%AE%AE%E7%94%A8%20Java%20%E9%87%8D%E5%86%99%20Rust)。

我给你[开个新对话](https://chatgpt.com/)，让你先说。

## 优化范围

| 场景 | 优化内容 | 适配模组（部分） |
| --- | --- | --- |
| 世界生成 | 噪声采样、生物群系查询、区块高度图更新 | Alex's Caves、ModernFix |
| 区块渲染 | 区块构建调度、遮挡剔除、半透明面排序 | Embeddium、Chloride |
| 光影 | 阴影视锥剔除、可见区块列表复用、顶点数据写入 | Oculus、Mekalus |
| 实体与动画 | 模型顶点数据复用、动画关键帧常量缓存 | GeckoLib、Citadel、东方女仆 |
| 地图 | 方块颜色采样、洞穴地图更新、雷达实体筛选 | Xaero's World Map、Xaero's Minimap |
| 音频 | 音效缓存 | TaCZ |

## 兼容性

客户端与独立服务端共用同一个 JAR。上表中的模组均为可选依赖，Stannum 会根据运行环境和模组版本选择适用的补丁。

1.20.1 使用 Forge 和 Java 17，1.21.1 使用 NeoForge 和 Java 21。每个版本的 JAR 都包含模组主体、启动 Agent 和 Windows、Linux x86-64 的 Velox 原生库。启动时会将模组主体释放到实例的 `cache/stannum` 目录。客户端在具备 `jdk.attach` 时还会调用本机 Java 辅助进程，为当前游戏加载启动 Agent。Agent 不可用时将跳过依赖它的优化。

原生库从发行包提取到系统临时目录。排查启动问题时可用 `-Dstannum.startup.autoAttach=false` 关闭自动附加，用 `-Dstannum.native=false` 关闭原生加速。

## 版本

[Releases](https://github.com/StannumMC/Stannum/releases) 提供正式版和标记为 Pre-release 的测试版。带 `alpha` 后缀的是开发构建。更新时请移除旧版 Stannum 或落幕曲优化包，避免同时加载。

## 运行状态与问题排查

在「模组列表 → Stannum → 配置」中可以查看已启用的优化数量、显存预留比例和音频缓存大小。

如果怀疑某项优化引起冲突，可以按模组 ID 单独关闭。例如，添加 JVM 参数 `-Dstannum.mod.embeddium=false` 并重启游戏，即可停用针对 Embeddium 的补丁。

[提交问题](https://github.com/StannumMC/Stannum/issues/new/choose) 时，请附上复现步骤、加载器和相关模组的版本，以及 `logs/latest.log` 中对应的日志片段。

## 许可协议

Stannum 使用 [Stannum License v1](LICENSE) · [中文文本](LICENSE_CN)。

随包提供的 [Velox](https://github.com/StannumMC/Velox) 由 Admilkk 和 Velox 贡献者维护，独立采用 [MPL-2.0](https://github.com/StannumMC/Velox/blob/main/LICENSE)。其源码权利不受 Stannum 许可限制。每个发行包的 `META-INF/velox/NOTICE` 中都附有对应版本的源码地址。

---

哦对了，这篇 README 也是 AI 写的。
