# 在独立仓库之间同步功能

[同步脚本](../tools/sync.mjs) 适用于两个可本地访问的 Git 仓库。它读取来源仓库当前分支的已提交差异，在目标工作区应用补丁。两个仓库各自保留提交历史，无需互设远程地址。脚本不会创建提交或推送。

## 一次性配置

在目标仓库根目录操作。已设置过本地来源和审阅进度时，直接进入下一节。重新克隆后需重新设置这两项，基线应选择已完成审阅的最后一笔来源提交。

```powershell
git config --local sync.source ../source-repo
$baseline = git -C ../source-repo rev-parse HEAD
git config --local sync.reviewed $baseline
```

示例假定目标仓库已经包含来源当前版本。若仍有待同步功能，请将上面的 `HEAD` 换成实际基线。来源路径和进度只写入本地 `.git/config`。建议来源仓库按功能提交，单独提交环境配置和定制文案。

## 每次同步

先确认来源仓库检出了预期分支。在目标仓库根目录运行，示例提交号替换为列表中的实际值。

```sh
node tools/sync.mjs list
node tools/sync.mjs preview abc1234
node tools/sync.mjs apply abc1234
git status --short
git diff
```

- `list` 按第一父提交顺序显示基线之后的提交。合并提交取相对第一父提交的差异。
- `preview` 展示候选补丁和排除的路径。默认只接收 Java 源码和测试、Mapper XML、小程序页面及样式、页面路由和编号 SQL。README、部署文件、环境配置、manifest、依赖清单及图片等需要自行核对、单独移植。
- 混合提交可以在提交号后追加一个或多个完整相对路径，例如 `node tools/sync.mjs preview abc1234 miniapp/src/pages/home/index.vue`。确认后将 `preview` 改为 `apply`，保留相同参数。
- `apply` 要求目标工作区干净。脚本先通过 `git apply --check` 检查补丁，冲突时停止。可按文件拆分移植，冲突部分参照源仓库差异手工合并，保留目标环境配置和公共文案。
- 对新增行的地址和凭据检测只能覆盖常见格式。逐行审阅文案、账号、日志和 SQL，特别检查 `git status` 列出的新增文件，它们不会出现在普通 `git diff` 中。

按[贡献指南](../CONTRIBUTING.md)验证修改。在目标仓库选择需要的文件进行暂存，执行 `git diff --cached`，确认后用独立的提交说明提交。最后更新本地审阅进度。

```sh
node tools/sync.mjs mark abc1234
```

**只有此前所有提交均已移植或明确跳过时，才推进进度。** 标记表示已审阅到该提交，之前的提交也会从待审列表中消失。脚本不会自动判断功能依赖或迁移是否已执行。
