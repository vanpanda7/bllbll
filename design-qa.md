# bllbll 界面改版实机对照

2026-12-12，Android 15 手机，深色薄荷主题，界面缩放 1.00 倍，未启用自定义图片。重点检查从侧栏进入内容、在选项卡和卡片间移动、搜索、选择卡片大小和详情页遥控器操作。

## 方案 1 和电影索引

| 方案 1 | Android 实机 |
| --- | --- |
| [![设计参照](docs/ui-concepts/index-1.png)](docs/ui-concepts/index-1.png) | [![最终电影索引](docs/ui-redesign/index.png)](docs/ui-redesign/index.png) |

两图都是电影索引、按播放量降序、首张卡获得焦点。原设计图为 1672 × 941，测试机为 3200 × 1440。对照时按相同宽度等比查看，图像未拉伸。Android 原生界面使用短边 720dp 的设计基准，测试机约为 1600 × 720dp，密度为 2，CSS 尺寸不适用。手机屏幕更宽，第二排海报露出的高度不同。保留了原有导航顺序、真实内容和用户列数。

侧栏图标和文字常显，选项卡和筛选行左对齐。首卡描边贴合封面，标题随焦点变色，评分和年份紧邻标题。实机首排前四张是橙色「付费」，后两张是蓝色「独家」，下一排可见粉色「大会员」。在本轮测试中，方向键可从首卡向上进入筛选，打开排序弹窗并取消后，按下回到原卡。

## 主要页面

| 操作 | 实机截图 | 观察结果 |
| --- | --- | --- |
| 1. 启动并进入推荐 | [推荐横卡](docs/ui-redesign/home.png) · [首卡按上](docs/ui-redesign/tabs.png) | 默认四列，作者、播放量和日期在封面下方，普通横卡获焦后显示可用的弹幕数。选项卡当前页有短线，遥控器指向的位置有描边。 |
| 2. 切换内容页 | [分类](docs/ui-redesign/category.png) · [直播](docs/ui-redesign/live.png) | 两页都显示四列，分类保留横向标签，直播保留开播角标、观众人数和主播信息。 |
| 3. 搜索和退格 | [输入](docs/ui-redesign/search.png) · [联想](docs/ui-redesign/suggest.png) · [结果](docs/ui-redesign/results.png) | 搜索键进入字母键盘，输入 123 并退格一次，输入框显示 12。中栏由历史切换为建议。提交后焦点位于「视频」，测试时加载了 8 张结果卡。 |
| 4. 调整卡片大小 | [页面设置](docs/ui-redesign/settings.png) · [横卡弹窗](docs/ui-redesign/size.png) | 在「设置 → 页面设置」分别修改视频横卡、影视海报或动态页。关闭设置回到列表即可看到更改。 |
| 5. 返回原页面核对 | [横卡 3 列](docs/ui-redesign/second-cards-large.png) · [海报 5 列](docs/ui-redesign/second-posters-large.png) | 通过实机界面树统计首行封面，横卡 4 → 3 → 4、海报 6 → 5 → 6，已恢复原设置。 |

推荐、首页选项卡、索引、搜索及结果图来自最终安装包。分类、直播、设置和大卡示例来自本轮调试版，最后调整了选项卡上方留白和横卡信息排版。

## 对照后修正

| 位置 | 发现与处理 | 复核 |
| --- | --- | --- |
| 电影海报下方 | [首版](docs/ui-redesign/focus-index.png)的完整上映日期和播放量被截断，「全部付费」容易理解成只看付费内容。电影优先展示评分和年份，缺少评分时保留可用的排序信息，筛选改为「全部价格」。 | [最终版](docs/ui-redesign/index.png)的六张海报说明完整，角标未被焦点框盖住。 |
| 搜索框和键盘 | [原输入框](docs/ui-review/06-search.png)裁切了提示文字。改成按文字高度布局，提高按键高度，给底部按钮留出空间。 | [新输入页](docs/ui-redesign/search.png)的提示词、六排按键和搜索按钮同时可见。 |
| 选项卡焦点 | [中间版本](docs/ui-redesign/before-tab-fix.png)的描边压到「视频」下缘。把顶部留白移到控件外，调整焦点底色的上下边距。 | [首页](docs/ui-redesign/tabs.png)和[搜索结果](docs/ui-redesign/results.png)的标签文字均在描边内，短线在描边下方。 |

## 推荐页滑动对照

同一手机、同一登录状态和主题，使用四列横卡，未启用壁纸。各预热一轮，再运行三轮，每轮重置 Android `gfxinfo` 统计，按右两次、下四次、上四次、左两次，按键间隔 200 毫秒。两版每轮结束时焦点都回到第一张卡。

| 版本 | 统计帧数 | 卡顿帧 | 各轮 P95 帧耗时 |
| --- | ---: | ---: | --- |
| 改版前深色薄荷 | 948 | 27（2.85%） | 11 / 12 / 12 毫秒 |
| 首页改版包（详情页调整前） | 957 | 28（2.93%） | 12 / 14 / 13 毫秒 |

本次短测的卡顿帧占比上升约 0.08 个百分点。三轮 P95 均略高，未测到流畅度改善。推荐内容会变化，短测不足以判断长期表现。后续应在相同片单和实际电视上复测。

## 第二轮实机对照

影视详情沿用[方案 2](docs/ui-concepts/index-2.png)的左侧片名、右侧横幅和暗色渐变。原图为 1672 × 941 的电影索引。详情页把导航区留给返回和播放操作，下方展示正片与花絮。横幅取自作品详情，保留应用内的真实片名和剧集。普通视频保留完整的 16∶9 封面，便于读图上的文字。

同一台手机、同一主题和界面缩放，3200 × 1440 实机截图按相同宽度等比查看。电影对照使用同一部片。普通视频从推荐页长按首卡选「详情」，前后内容会随推荐刷新，比较的是信息层级和按键路径。

| 页面 | 改版前 | 最终包 |
| --- | --- | --- |
| 电影 | [![原电影页](docs/ui-detail/before-film.png)](docs/ui-detail/before-film.png) | [![新电影页](docs/ui-detail/film.png)](docs/ui-detail/film.png) |
| 普通视频 | [![原视频页](docs/ui-detail/before-video.png)](docs/ui-detail/before-video.png) | [![新视频页](docs/ui-detail/video.png)](docs/ui-detail/video.png) |

### 发现与复核

| 优先级 | 观察 | 修正与结果 |
| --- | --- | --- |
| P0 | 检查打开详情、聚焦与退出是否阻断操作。 | 三个样本均可进入和退出，未发现阻断。未对实际播放或交易进行验收。 |
| P1 | [中间版本](docs/ui-detail/first-film.png)的付费电影页首为橙色，正片仍为粉色。原版观看次数显示两次。 | [最终版](docs/ui-detail/film.png)中《精灵旅社4》页首、原版和中文均为橙色「付费」，观看次数只出现一次。[电视剧](docs/ui-detail/tv.png)的会员分集为粉色。 |
| P1 | [首次按键](docs/ui-detail/first-key.png)落在返回键，长简介按下会跳到追剧。 | 播放为默认焦点。用确定键[展开](docs/ui-detail/expanded.png)和[收起](docs/ui-detail/collapsed.png)简介，焦点留在简介上。向下回到播放。 |
| P2 | [调整前](docs/ui-detail/second-film.png)按钮放大时左边缘略有裁切。 | 四周预留放大空间。最终版电影和普通视频页的播放按钮焦点圆角完整。 |

### 遥控器操作

- 在《风犬少年的天空》中从播放进入排序，将 16 集正片切换到[倒序](docs/ui-detail/reversed.png)，首卡变为第 16 集。切回正序，向下再向右定位到[第二集](docs/ui-detail/episodes.png)，继续向下进入[花絮和预告](docs/ui-detail/extras-row.png)。
- 普通视频从播放向右落在点赞，按左回到播放，按下进入[标签行](docs/ui-detail/video-down.png)。本次样本有 UP 主、简介、互动按钮及合集，未返回分区名。只移动焦点，未触发账户互动。

## 第三轮横版视频卡片

同一手机横屏 3200 × 1440，深色薄荷主题，四列，截取「热门」第一页。两次首行四个标题相同，播放量和相对发布时间随接口更新。测量时卡片没有获得焦点，避免缩放影响数值。

| 调整前 | 渐变叠放后 |
| --- | --- |
| [![原卡片](docs/ui-cards/before-hot.png)](docs/ui-cards/before-hot.png) | [![新卡片](docs/ui-cards/hot.png)](docs/ui-cards/hot.png) |

| 实机尺寸 | 调整前 | 调整后 |
| --- | ---: | ---: |
| 封面宽 × 高 | 706 × 397 px | 706 × 397 px |
| 标题顶部相对封面下边缘 | 下方 18 px | 上方 68 px |
| 单卡高度 | 588 px | 518 px |
| 相邻两行起点间距 | 628 px | 558 px |
| 第三排在屏幕内的高度 | 12 px | 152 px |

卡片保留两行标题和原有 40 px 行间空隙。单卡少了 70 px，约 11.9%。定高渐变跟随主题底色，在卡片创建时生成。未增加封面请求、模糊处理或滚动时取色。

- [推荐四列](docs/ui-cards/home.png)展示作者、播放量和日期。[六列](docs/ui-cards/six.png)宽度不足时省略日期。六列测完后已恢复四列，八张完整卡片均重新显示日期。
- 焦点描边包住整张卡。从[首卡](docs/ui-cards/focus.png)向右、向下到[第二行第二张](docs/ui-cards/down.png)，再向上、向左，焦点回到首卡。长按出现[快捷操作](docs/ui-cards/menu.png)，标题继续可读。
- 仅调整共用视频横卡。竖版影视海报、直播卡和播放流程保持原样。本轮未在播放器内或浅色主题下实测，未重新统计滑动帧耗时。

## 点播快捷设置

以下截图为加入快捷设置时的布局。后续已将选集列表的下箭头移至底栏最左侧。默认从播放键按一次左键可到达该入口。

[手机横屏](docs/ui-quick/initial.png)上，播放键和下一集右侧依次显示画质、弹幕、倍速和模式。状态文字随现有播放设置更新。原弹幕开关和完整设置仍可使用。手机截图取自静音且暂停进度上报的临时验证包，随后已覆盖安装正常版。下列模拟器测试使用交付的 Debug 包。

| 场景 | 实测结果 |
| --- | --- |
| 播放中打开画质 | 1280 × 720 上按下，再向右两次到[画质](docs/ui-quick/qualityfocus.png)。[弹窗](docs/ui-quick/quality.png)超过 4 秒仍保留控制栏。按返回后[焦点回到画质](docs/ui-quick/qualityreturn.png)，不操作时控制栏[正常收起](docs/ui-quick/hidden.png)。 |
| 弹幕的两条入口 | 直接打开[弹幕设置](docs/ui-quick/danmaku.png)并关闭，按一次返回后[焦点仍在弹幕](docs/ui-quick/danmakureturn.png)。用[原图标重新打开](docs/ui-quick/danmakuon.png)后文字同步。经完整设置进入，返回落在[弹幕设置一行](docs/ui-quick/fullback.png)。 |
| 速度和播放模式 | 修改后焦点分别留在 [1.5×](docs/ui-quick/speedselected.png) 和 [单集循环](docs/ui-quick/modeselected.png)。[播放模式列表](docs/ui-quick/mode.png)保留原有选项。 |
| 960 × 720、TextureView、所有自定义按钮开启 | [3× 快捷按钮](docs/ui-quick/narrowspeed.png)与[选择菜单](docs/ui-quick/narrowmenu.png)一致。按右键能到达[末端的关闭按钮](docs/ui-quick/narrowend.png)，按左键可[回到画质](docs/ui-quick/narrowquality.png)，时间始终在右侧。 |
| 暂停时换画质 | 从 480P [选中 360P](docs/ui-quick/narrow360.png)。切换生效前仍显示[原画质](docs/ui-quick/narrowselected.png)，继续播放并切换实际视频轨道后显示 [360P](docs/ui-quick/qnpaused.png)。 |

本次验证关注操作、焦点以及显示值。未测量倍速播放的音视频流畅度，未改动播放内核。

## 小米电视并存版

同一台电视上有两个安装包。小米电视系统记录显示，12 月 12 日 22:26 启动的应用是 `blbl.cat3399`。随后打开 `blbl.cat3399.tv`，实机首页能看到自定义背景和渐变视频卡。该版本当时沿用了紫色默认主题，两个包也共用白底紫色图标。

本次用 `bash gradlew -PstandaloneTv=true :app:assembleDebug :app:testDebugUnitTest` 构建 [Blbl TV](dist/bllbll-tv-debug.apk)。电视版沿用 `blbl.cat3399.tv`，仅在没有手动选择主题时默认深色薄荷。常规构建保持原包名和默认主题。

| Android TV 11 模拟器应用列表 | 未设置主题时的电视版首页 |
| --- | --- |
| [![两种桌面入口](docs/ui-tv/launcher.png)](docs/ui-tv/launcher.png) | [![深色薄荷首页](docs/ui-tv/mint.png)](docs/ui-tv/mint.png) |

在模拟器上，从前一版 Blbl TV 覆盖安装后，预先指定的紫色主题仍生效。用方向键和确定键选中深底 Blbl TV 图标后，前台包名为 `blbl.cat3399.tv`，首页加载了 12 张视频卡。上述截图是模拟器上的新版效果。

## 验证范围

Debug 构建、46 组共 176 个单元测试、签名与对齐检查通过。覆盖安装后已核对登录头像和设备安装包校验值。续看集数和时间阈值、封面回退、免费与付费标识的组合由单元测试覆盖。未用真实续看记录验证跳转。

本次使用 Android 15 手机横屏、Android 11 模拟器和 ADB 按键，未覆盖实体电视与遥控器、超大字号、叠加自定义壁纸或长时间播放。上面的推荐页帧统计来自上一轮。详情页没有新增帧耗时对照。动态、我的、UP 主页本轮未逐页验收。

final result: passed
