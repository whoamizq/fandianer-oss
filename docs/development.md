# 开发指南

先按 [README](../README.md) 启动项目。建议从实际订单开始调试，再阅读推荐算法或定时任务。

## 环境与登录

| 用途 | 前端开发配置 | 服务端 |
| --- | --- | --- |
| 只看页面 | 无需配置 | 不需要 |
| 本机联调 | `VITE_USE_MOCK=false`，`VITE_MOCK_LOGIN=true` | `dev`，使用本地模拟身份 |
| 调试微信登录 | 上述两项都设为 `false`，使用小程序端 | 配置 `WX_APPID` 和 `WX_SECRET`，同时设置 `APP_WX_MOCK_ENABLED=false` |
| 发行构建 | 两个模拟开关强制关闭 | `prod`，使用真实微信登录 |

前端开发变量写入 `miniapp/.env.development.local`，修改后重启开发服务器。H5 默认通过 Vite 把 `/api` 转发至本机 8080，小程序默认请求 `http://127.0.0.1:8080`。自定义地址用 `VITE_API_BASE_URL`，填写服务根地址，不加 `/api`。客户端变量对用户可见，禁止填写 AppSecret。

本机联调模式下，登录页显示当前开发服务器地址。登录失败时可重试或修改地址，登录后也可以在设置页切换。只填写可信的 HTTP 或 HTTPS 服务根地址，留空恢复默认值。客户端先在不携带令牌的情况下请求 `/api/app/auth/me`，确认切换后清除本地登录态。图片和上传接口跟随当前服务器。前端示例模式、真实微信登录和发行构建均忽略地址覆盖。

开发版小程序默认使用 `mock_demo1`。验证协作时，可在第二个独立会话的微信开发者工具控制台执行 `wx.setStorageSync('fd_mock_code', 'mock_demo2')`，退出再登录，使用第一个成员生成的 6 位邀请码加入家庭。模拟身份只能用于隔离的开发环境，不要把开发服务暴露到公网。

[Compose](../deploy/docker-compose.yml) 仅提供本地 MySQL 与 Redis。宿主机端口分别为 `13306` 和 `16379`，可通过 `MYSQL_PORT`、`REDIS_PORT` 覆盖。两个终端须使用相同变量。使用已有服务时，还可配置 `MYSQL_HOST`、`MYSQL_USER`、`MYSQL_PASSWORD` 和 `REDIS_HOST`。开发库固定为 `fandianer`，请使用独立的空实例或专用数据库。

手动初始化时，按编号在 MySQL 8 上执行 [01 至 10](../sql/)，客户端字符集选 utf8mb4。只对空库做全量初始化。已有数据卷重启时不会自动执行新增 SQL，升级前备份后仅应用缺少的迁移。特别注意，08 会将旧数据中的 0 迁为 -1，重复执行会覆盖明确选择的「不辣」。

## 第一个接口请求

在本机开发环境用 PowerShell 运行。首次调用会创建一个演示账号和家庭，后续调用复用该身份。

```powershell
$api = 'http://127.0.0.1:8080/api/app'
$login = Invoke-RestMethod "$api/auth/login" -Method Post -ContentType 'application/json' -Body '{"code":"mock_tutorial"}'
if ($login.code -ne 0) { throw $login.msg }
$headers = @{ 'fandianer-token' = $login.data.token }
if (-not $login.data.hasFamily) {
    $family = Invoke-RestMethod "$api/family/create" -Headers $headers -Method Post -ContentType 'application/json' -Body '{"name":"Demo"}'
    if ($family.code -ne 0) { throw $family.msg }
}
$dishes = Invoke-RestMethod "$api/dish/list?scope=2&pageSize=5" -Headers $headers
if ($dishes.code -ne 0) { throw $dishes.msg }
$dishes.data.list | Select-Object id, name, estimateMinutes
```

返回体遵循 `{ code, msg, data }`，其中 `code = 0` 表示请求成功，分页数据为 `{ total, list }`。小程序在 [request.js](../miniapp/src/utils/request.js) 统一携带令牌和解包。若接口文档可访问但登录失败，请先检查数据库与 Redis 连接。

## 从页面跟到 SQL

### 1. 选择菜品并点单

在 [订单确认页](../miniapp/src/pages/order/confirm.vue) 选择份数，跟进 [API 封装](../miniapp/src/api/index.js) 的 `orderCreate` 和 [OrderService.create](../server/src/main/java/com/fandianer/app/service/OrderService.java)。

请求 `POST /api/app/order/create`，例如 `{"mealType":1,"dishIds":[1],"servings":2}`。未指定日期时默认为当天。订单按家庭、日期、餐次和轮次区分。观察同餐待接单时追加菜品，以及完成后再点单时轮次的变化。

### 2. 核对采购量

[ShoppingService.rebuildWeek](../server/src/main/java/com/fandianer/app/service/ShoppingService.java) 从周一至周日的有效订单重算清单。菜谱用量按一人份标注，乘以订单份数后按食材和单位合并，过滤常备食材。修改订单份数后可对照以下两个接口。

| 接口 | 核对内容 |
| --- | --- |
| `GET /api/app/shopping/meal?orderId=订单ID` | 本餐用量、对应的整周用量 |
| `GET /api/app/shopping/list` | 本周汇总、分类与勾选状态 |

### 3. 复现并发冲突

从清单读取一个未勾选项的 `id` 和 `version`。向 `POST /api/app/shopping/check` 连续提交两次相同请求，例如 `{"id":42,"checkStatus":1,"version":3}`，将示例数字换成实际值。

第一次应返回 `data.ok=true`，版本加一。第二次仍携带旧版本，[条件更新](../server/src/main/java/com/fandianer/domain/mapper/ShoppingItemMapper.java) 影响零行，响应中 `data.ok=false` 且 `data.item` 为最新状态。[采购页](../miniapp/src/pages/shopping/index.vue) 用它校正当前行。可独立运行 [ShoppingServiceTest](../server/src/test/java/com/fandianer/app/service/ShoppingServiceTest.java) 查看冲突和跨家庭访问的服务层测试。

## 菜谱查重与归档

- 新建菜谱时省略 `id` 或传 `null`，服务端也兼容旧客户端的非正数 ID。点单、加菜、换菜时同名优先家庭菜谱，管理列表保留所有记录。首页推荐按评分排序，同分优先家庭菜谱，按名称去重后再取前几道。
- 在公用推荐中连续导入同一模板。首次导入返回 `{id, name, created: true}`，再次导入返回家庭已有的同名菜谱 ID 和 `created: false`。编辑候选中的公用模板会先导入再打开编辑页。
- 新建或更名时，家庭内存在未归档的同名菜谱会返回业务码 `1004`。确认后携带 `allowDuplicate=true` 再提交。导入和保存按家庭加行锁，等待锁的事务使用 READ COMMITTED 读取已提交的结果。
- 长按家庭菜谱或从详情页选择归档。默认列表排除已归档菜谱，历史记录仍保留。使用 `GET /api/app/dish/list?scope=1&status=3` 查询，在「已归档」列表恢复。公用模板只能隐藏。
- 从多选点单进入「随手记」，保存后新菜置顶并在未满 3 道时自动选中。从已有订单的加菜入口进入，保存后直接追加到当前订单。两次写入独立提交，加菜失败时仍可在菜谱库找到已保存的菜品。

## 随手记与食材库

在「随手记」中只填菜名即可保存。打开「添加食材」后可以按名称搜索，例如输入「肉」可找到五花肉和鸡胸肉。找不到时，选择单位并指定共享范围，新建的食材会直接加入本次编辑的菜谱。食材在创建时单独保存，取消编辑菜谱不会撤销食材创建。

- `GET /api/app/ingredient/list?keyword=肉` 查询当前家庭可用的公用及家庭食材。选择器在首次打开时获取列表，输入时在本地筛选。
- `POST /api/app/ingredient/create` 可提交 `{"name":"芦笋","unit":"克","category":1,"share":false}`。名称去除首尾空白后为 1 至 20 个字符，单位默认「克」，分类默认蔬菜。`share=false` 仅当前家庭可见，`true` 或省略时对所有家庭可见。
- 返回 `{id, name, unit, category, created}`。若可见范围内已有同名食材，则返回已有记录和 `created=false`，保留原单位和可见范围。当前数据库的食材名称索引非唯一，同时创建同名食材仍可能产生重复记录。
- 可用两个不同家庭的账号验证隔离。家庭 A 新建专用食材后，家庭 B 无法搜索该食材，也不能用它保存菜谱或手动追加采购项。家庭 A 按每份 100 克保存菜谱、点单 2 份后，本餐清单应显示 200 克。

## 推荐换批

首页请求 `GET /api/app/dish/recommend?limit=3&exclude=1,2,3`。服务端忽略无效 ID，最多识别 200 个不同 ID，并排除当前家庭可见的同名菜谱。没有新结果或达到上限后，客户端重新开始一轮。

## 厨房计时

每笔订单使用一条会话。接单后仍停留在首页，点击「开始做饭」才按订单进入厨房。`POST /api/app/cook/start` 和补录接口使用 `orderId`，阶段推进和暂停仍使用 `sessionId`。菜品完成标记通过 `POST /api/app/cook/dish-done` 更新，提交 `orderId`、`orderDishId` 和布尔值 `done`。

首页优先显示制作中、已接单、部分换菜、待接单的订单。前两类回看 14 天，后两类回看 1 天。跨天订单显示日期。

用一笔两道菜的订单验证以下流程。

1. 接单后确认尚未计时。进入厨房，勾选再取消一道菜，计时应连续。
2. 离开厨房后从首页点击「继续」。自动暂停的会话应恢复计时，手动暂停的会话应保留暂停状态。未结束的会话仍受三小时超时任务约束。
3. 完成后分别评分。事先记录过餐费时可猜金额，跳过或揭晓均不修改账单。
4. 日报应增加一餐、两道菜。周报的实测平均耗时排除手动补录。

### 从 09 升级

使用 MySQL 8.0.16 或更高版本。先处理正在计时和部分完成的订单，再停止写入并备份数据库。使用遇错即停的客户端执行一次 [10_cook_order_level.sql](../sql/10_cook_order_level.sql)，完成后一起更新后端与小程序。旧客户端按菜品发起计时，与新接口不兼容。

迁移保留每笔订单最早的会话 ID，历史时长沿用各菜耗时之和，无法消除旧记录中的重叠时间。合并的历史阶段或缺失的阶段按 30%、50%、20% 估算。脚本会删除合并后的冗余会话和阶段。MySQL DDL 会隐式提交，如需回滚请还原完整备份。

## 扩展示例

给菜谱列表增加「最长烹饪时间」筛选，可以复用已有字段 `estimateMinutes`。

1. 在 [DishController.list](../server/src/main/java/com/fandianer/app/controller/DishController.java) 增加可选整数参数 `maxMinutes`，拒绝非正数。
2. 在 [DishService.list](../server/src/main/java/com/fandianer/app/service/DishService.java) 的分页条件中加入 `.le(maxMinutes != null, Dish::getEstimateMinutes, maxMinutes)`。保留家庭、模板和隐藏菜品的过滤条件。
3. 在 [菜谱列表](../miniapp/src/pages/dish/list.vue) 传参，同步更新示例数据过滤逻辑。确认不传参数时结果不变、恰好等于阈值的菜品仍可见，且 `total` 在分页前计算。

## 发布检查

- 在 `miniapp/src/manifest.json` 的 `mp-weixin.appid` 配置自己的微信 AppID，勿将真实配置提交到公共仓库。顶层 `appid` 对应 DCloud 应用。配置微信合法域名并启用域名校验。
- 将 HTTPS 服务根地址写入 `miniapp/.env.production.local` 的 `VITE_API_BASE_URL`。运行 `npm run build:mp-weixin`，导入 `dist/build/mp-weixin/`。发行包需要真实微信登录，H5 未提供独立的生产登录方案。
- 服务端启用 `SPRING_PROFILES_ACTIVE=prod`，注入 `MYSQL_USER`、`MYSQL_PASSWORD`、`WX_APPID`、`WX_SECRET` 与 `PUBLIC_BASE_URL`。按部署环境配置 `MYSQL_HOST`、`MYSQL_PORT`、`MYSQL_DB`、`REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD`。图片地址使用可访问的 HTTPS 根地址，末尾不加斜杠。
- 检查生产环境未启用模拟登录，网关仅开放必要的 API。生产配置关闭 Springdoc 文档生成，网关也应限制文档静态资源。公开读图路径 `/api/open/file/{key}` 不校验登录，持有链接即可读取。涉及私密图片时应加入授权或签名访问。
- [FileStorage](../server/src/main/java/com/fandianer/storage/FileStorage.java) 默认使用 MySQL 保存图片，单文件限制 5 MB。替换存储时需实现该接口，并安排历史文件迁移或兼容读取。
