# Play listing - Chinese (Simplified) (zh-CN)

The Chinese (Simplified) text of the three store fields of `com.sza.filler`, rendered by
`tools/locale/render-translations.ps1` from [PLAY_LISTING.md](PLAY_LISTING.md) and
`tools/locale/dictionaries/zh.json`; never edit it by hand. The headings are the console's field names.

## Title

Filler: Fill Storage Space

## Short description

用临时文件填满存储设备的空闲空间，然后将其删除

## Full description

Filler 用临时文件填满存储设备的可用空间，然后将其删除。您自己的文件保持不变。

选择位置
在 Android 文件夹选择器中选取内部存储、存储卡或其中的文件夹，也可以直接在 Filler 自己的文件夹中开始。Filler 显示它测得的可用空间以及为系统保留的空闲部分。默认保留 1 GB；运行前您可以将其调低，最少可到 10 MB。

在手机上，点按“使用应用文件夹”即可返回 Filler 自己的文件夹。

填充并跟踪进度
写入任何内容之前，会有一次确认，列出文件夹、写入量和保留的空闲部分。运行期间，您可以看到已写入的数量、百分比和剩余时间。随时可以停止，此前写入的文件会被删除。

始终清理
Filler 只删除自己写入的文件，绝不删除其他任何内容。它保存这些文件的清单，因此在停止、写入错误、重启或存储卡被移除之后，只要存储设备重新可用，它就会提示删除剩下的文件。

按计划运行
保存一个计划，Filler 就会在设定的开始时间和间隔、应用关闭时填充某个文件夹，即使手机重启过也一样，然后删除这些文件。每个计划保留您选择的可用空间（默认 1 GB），每次运行都会连同时间和结果列出。 可调整大小的主屏幕微件会显示活跃计划、上次状态和即将执行的任务，并提供全部运行与暂停/恢复控制。

任何设备，还有手表
Filler 支持触摸、键盘、鼠标和 D-pad，支持纵向和横向屏幕，可在手机、平板电脑和其他 Android 设备以及 Wear OS 手表上使用。

隐私
Filler 没有网络访问权限：没有账号，没有使用分析，没有广告，没有跟踪。任何内容都不会离开您的设备。

Android 应用的界面提供 13 种语言。

## What's new

计划现在可以设置开始时间、重复间隔和各自的保留空间，可调整大小的主屏幕小部件会列出它们，并提供“全部运行”和“全部暂停”。新的设置界面包含语言、颜色主题、“保持屏幕常亮”、诊断日志和关于。帮助以离线页面打开，并附有键盘快捷键概览。手表应用已重新构建，提供颜色主题、设置和 Filler 卡片，可在手机上打开 Filler，并在启动时显示应用图标。
