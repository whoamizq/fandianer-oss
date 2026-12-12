# 参与开发

建议先阅读[开发指南](docs/development.md)。提交问题时请提供运行模式、版本、最小复现步骤、预期结果和实际结果。请移除日志中的令牌、微信身份标识和真实用户数据。

## 修改约定

- Java 使用 4 个空格，Vue 和 JavaScript 使用 2 个空格。公共实体和 Mapper 放入 `domain`，小程序接口按 `app/controller`、`app/service`、`app/dto`、`app/vo` 分层。
- 小程序使用 `/api/app/**`，后台预留 `/api/admin/**`，`/api/open/**` 仅用于公开读取。业务数据范围从登录上下文取得，更新前校验资源归属。
- 新业务表按项目约定包含 `del_flag`、`create_by`、`create_time`、`update_by`、`update_time`，与 MyBatis-Plus 字段填充配置保持一致。新增迁移使用下一个编号，并说明已有数据库的升级步骤。
- 客户端请求统一放在 `miniapp/src/api`。变更返回结构时同步更新示例数据和使用该接口的页面。

## 提交前

在项目根目录运行以下命令。测试使用 JUnit 5，放在 `server/src/test/java` 对应包下，文件名以 `Test.java` 结尾。

```sh
mvn -f server/pom.xml test
cd miniapp
npm ci
npm run build:mp-weixin
npm run build:h5
```

提交说明可采用 `feat(dish): 增加菜谱时长筛选`。合并请求请写明行为变化、验证结果和所需 SQL，涉及界面调整时附开发者工具截图。提交前检查新增文件、域名、密钥和调试配置。

维护多个独立仓库时，可参考[按提交同步功能](docs/sync.md)。
