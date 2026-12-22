# 录演示用的 adb 命令

只对 debug 包有效。下面的 `adb` 都指 `adb -s emulator-5554`（模拟器 sgd）。在 Git Bash 里照抄即可。

## 打中文

1. 先在 App 里点一下输入框（问小岛、存档对话都行），让它拿到焦点。
2. 再发：

```bash
adb shell am broadcast -a com.shiguangdao.app.DEMO -p com.shiguangdao.app --es type "'元旦三天想出去玩，去哪儿？'"
```

文字会一个字一个字出现，约 90ms 一个，跟手打一样。打完自己点发送。

中文外面要套两层引号：外层 `"`、里层 `'`。只套一层的话，带空格或括号的句子会被 adb 拆断。

## 模拟“刚复制了一条小红书链接”

```bash
adb shell am broadcast -a com.shiguangdao.app.DEMO -p com.shiguangdao.app --es clip "'【香港｜上环糖水铺】 http://xhslink.com/a/xxxx 复制本条信息，打开小红书App查看'"
```

这一步只写剪贴板。App 要在后台时发；切回 App，首页就会出现“刚复制了一条小红书链接 · 存进来”。链接换成真实的分享链接。

## 旅途中那一段

行程页只在“现在”落在行程日期内时才显示“旅途中 · 第 N 天”。录之前把时间和位置定好：

```bash
adb shell setprop debug.sgd.now 2027-01-01T13:10      # App 里的“现在”，格式 yyyy-MM-ddTHH:mm
adb emu geo fix 114.1722 22.2988                       # 当前位置：尖沙咀（经度在前）
adb shell pm grant com.shiguangdao.app android.permission.ACCESS_FINE_LOCATION
adb shell pm grant com.shiguangdao.app android.permission.ACCESS_COARSE_LOCATION
```

先授权，录的时候就不会弹系统的英文权限框。`pm clear` 之后要重新授权。

录完把时间改回真实时间：

```bash
adb shell setprop debug.sgd.now ""
```

## 推荐顺序

1. `adb shell pm clear com.shiguangdao.app`，重新打开，点“同意”。
2. 首页 → 问小岛，用上面的命令打“元旦三天想出去玩，去哪儿？”。
3. 香港 →“排一下”→ 2 天、1 月 1 日 →“开始排”。
4. 回首页点“香港回来了”去存档，节奏那题打“有点赶，走太多了”，下一题打“早上起不来，第一站别太早”。
5. 回到行程，点“重新排一次”，顶上出现“和上次比”。
6. 设好上面的时间和位置，重开行程页，点“旅途中”下面的输入框，打“上午逛完中环好累，下午想回酒店歇着，晚上有啥推荐？”。
7. 小岛给出外卖和晚上去处，点“今天的安排改好了”回到行程，下午变成休息块。
8. 我的 →“以余淮身份看看”。
