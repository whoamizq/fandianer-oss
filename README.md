# 饭点儿 · Fandianer

用 Spring Boot 和 uni-app 实现的家庭用餐协作小程序。适合学习 Java 后端与微信小程序联调，也可以作为带登录、数据隔离、共享清单和文件上传的二次开发起点。

从「番茄炒蛋做几份」开始，可以跟踪一笔订单怎样生成采购清单、两名成员同时勾选时怎样处理冲突，以及烹饪记录怎样汇总成周报。

**[开发指南](docs/development.md) · [贡献指南](CONTRIBUTING.md) · [MIT 许可](LICENSE)**

## 先运行前端

准备 Node.js 22.12+ 和 npm。在项目根目录执行以下命令，无需微信密钥、数据库或后端服务。

```sh
cd miniapp
npm ci
npm run dev:h5
```

打开终端显示的地址，点击「进入演示」。可切换推荐批次、查看采购清单和周报。首页先记录餐费，再接单并开始做饭，完成后可体验猜餐费。示例数据仅用于展示，部分写操作模拟成功，刷新后不会持久化。

要在微信开发者工具中体验，改用 `npm run dev:mp-weixin`，导入 `miniapp/dist/dev/mp-weixin/`，使用测试号或游客模式。

## 接入真实后端

准备 JDK 17、Maven 3.6.3+ 和 Docker Compose v2。下列两个终端均从项目根目录开始。

已有数据库升级前请先阅读[从 09 升级](docs/development.md#从-09-升级)。整餐计时会合并历史会话，执行迁移前请备份。

**终端一** 启动 MySQL 8、Redis 7 和 API。MySQL 首次使用空数据卷时自动按文件名执行 [SQL 脚本](sql/)，加载 60 道模板菜谱。

```sh
docker compose -f deploy/docker-compose.yml up -d --wait
cd server
mvn spring-boot:run
```

本地接口文档可访问 [Knife4j](http://127.0.0.1:8080/doc.html) 或 [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs)。

**终端二** 将 [miniapp/.env.example](miniapp/.env.example) 复制为同目录的 `.env.development.local`，然后重启前端。以下命令使用 PowerShell，已安装依赖可跳过 `npm ci`。

```powershell
Set-Location miniapp
Copy-Item .env.example .env.development.local
npm ci
npm run dev:mp-weixin
```

此时使用开发身份登录，业务数据写入本地数据库。首次登录创建家庭后，在「公用推荐」中选一道菜下单，切换「这一顿要买」和「这一周」确认勾选状态一致。切换运行模式前请先退出登录。

## 值得阅读的代码

| 场景 | 实现要点 | 从这里开始 |
| --- | --- | --- |
| 登录与家庭协作 | 微信登录、Sa-Token 会话、邀请码和家庭数据范围 | [AuthService](server/src/main/java/com/fandianer/app/service/AuthService.java) · [FamilyContext](server/src/main/java/com/fandianer/common/context/FamilyContext.java) |
| 菜谱与推荐 | 模板导入去重、同名确认、归档恢复与个性化推荐 | [DishService](server/src/main/java/com/fandianer/app/service/DishService.java) · [RandomService](server/src/main/java/com/fandianer/app/service/RandomService.java) |
| 食材库 | 随手记选填食材、名称搜索、新建公用或家庭食材 | [IngredientService](server/src/main/java/com/fandianer/app/service/IngredientService.java) · [食材选择器](miniapp/src/pages/dish/edit.vue) |
| 点单与采购 | 事务、订单轮次、按份数汇总需求、版本号条件更新 | [OrderService](server/src/main/java/com/fandianer/app/service/OrderService.java) · [ShoppingService](server/src/main/java/com/fandianer/app/service/ShoppingService.java) |
| 烹饪与统计 | 整餐计时、逐菜勾选与评分、自动暂停、补录和统计 | [CookService](server/src/main/java/com/fandianer/app/service/CookService.java) · [CookMaintenanceJob](server/src/main/java/com/fandianer/job/CookMaintenanceJob.java) |
| 小程序工程 | Vue 3、Pinia、请求封装、接口与示例数据切换 | [请求层](miniapp/src/utils/request.js) · [API 层](miniapp/src/api/index.js) · [用户状态](miniapp/src/stores/user.js) |

## 当前边界

每个家庭默认最多 2 名成员，每单最多 3 道菜，用餐份数可单独调整。费用按餐记录总额。预算档位仅保存，微信订阅提醒尚未接入。管理端仅预留鉴权入口。H5 用于本地开发预览，正式登录面向微信小程序。

开发环境只监听本机，支持模拟身份。发布前请按[环境配置与发布检查](docs/development.md#发布检查)切换到生产配置，并使用自己的微信应用与 HTTPS 域名。

## 许可

采用 [MIT License](LICENSE)，允许修改、分发和商用，分发时请保留版权及许可声明。第三方依赖遵循各自的许可证。
