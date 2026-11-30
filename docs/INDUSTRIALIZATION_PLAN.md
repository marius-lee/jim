# J-IM 工业化改造方案

> 目标边界（已确认）：中小生产规模（千～万级在线）、MySQL + Redis、自建账号 + JWT、**保持现有 TCP/WS 包格式、命令码 1～20 与 HTTP API 向后兼容**。
> 交付方式：先出本方案，再完成**一期核心实现**；后续阶段按路线图推进。
>
> 说明：本地编译/测试所需命令见第 10 节；若环境未安装 JDK 8+ 与 Maven，需先安装后执行。

---

## 1. 改造目标与非目标

### 1.1 目标

1. 把 J-IM 从「可运行的通信框架」改造成「可上线运维的中小规模 IM 服务」。
2. 补齐当前最致命的短板：**假鉴权、无可信存储、无可靠投递语义、关键路径空指针风险、无健康/指标接口**。
3. 所有改造以**增量、可降级、可回滚**为原则，旧客户端与旧 HTTP 调用方无需改动。
4. 建立清晰的分层与 SPI，使后续阶段（网关、分片、多机房）可以平滑演进。

### 1.2 非目标（本方案不承诺）

- 不追求微信/飞书级别的十亿级连接、多机房多活、端到端加密、全链路合规审计。
- 一期不引入注册中心、消息队列（Kafka/Pulsar）、分库分表中间件。
- 一期不做完整的好友/群组管理、消息撤回（15/16）、已读回执、推送（J-PUSH）。
- 一期不重写自定义 TCP 协议帧格式；加密/压缩标志位仍为预留能力。

---

## 2. 现状差距（改造依据）

| 差距 | 现状 | 一期处理 |
|---|---|---|
| 鉴权 | `AuthReqHandler` 仅回显 token；demo 登录不校验密码 | 引入 JWT + PBKDF2 + 账号 SPI，`jim.security.mode=jwt` 时自动替换登录/鉴权处理器 |
| 可信存储 | Redis 是唯一存储，无 DB 落地 | 引入 MySQL 可信源：`im_account` / `im_message` / `im_offline_queue` |
| 幂等 | 无消息去重，重发会产生重复消息 | `msg_id` 唯一键 + `INSERT IGNORE` / `exists()` |
| 离线消息 | Redis PUSH 读后即删，无确认 | DB 离线队列表，读取后确认；二期补 ACK 后再改为「确认后删除」 |
| 查询健壮性 | 多处未判空即拆箱/序列化 | 修复 `Chat/Login/User/Message/Handshake` 五个 Handler |
| SSL 开关 | `jim.ssl` 未被 builder 读取 | `PropertyImServerConfigBuilder` 修复 |
| 可观测 | 只有日志和命令计数 | `MetricsRegistry` + `/api/health` + `/api/admin/metrics` |
| 运维配置 | 只有一个 demo properties | 增加 `jim-industrial.properties` 模板与 `docs/db/schema.sql` |

---

## 3. 目标架构（中小规模）

```
                    ┌──────────────────────────────┐
    TCP / WS / HTTP ─▶  t-io 单端口接入 (JimServer) │
                    │  ProtocolManager 协议识别     │
                    └───────────────┬──────────────┘
                                    │
                    ┌───────────────▼──────────────┐
                    │ CommandManager (cmd 1~20)    │
                    │  + JWT 鉴权处理器（可插拔）   │
                    │  + 可靠消息异步处理器         │
                    └───────┬───────────────┬──────┘
                            │               │
              ┌─────────────▼──────┐  ┌─────▼────────────────┐
              │ Redis               │  │ MySQL（可信源）       │
              │ 在线状态/终端/缓存   │  │ account/message/queue │
              │ 集群 Pub/Sub（可选） │  │ 幂等/历史/离线        │
              └────────────────────┘  └──────────────────────┘
                            │
                    ┌───────▼──────────────┐
                    │ HTTP: /api/health    │
                    │      /api/admin/metrics │
                    │      原有 /api/message/send 等 │
                    └──────────────────────┘
```

设计原则：

- **协议层不变**：帧格式、cmd 码、响应体结构保持兼容；新能力通过 `extras` 与新增 HTTP 接口承载。
- **存储分层**：Redis 管「在线与快路径」，MySQL 管「可信与可查询」。
- **开关化**：`jim.store.jdbc.enabled` / `jim.security.mode` 控制是否启用新链路，默认关闭，回滚只需改配置。
- **可插拔**：账号、消息存储、指标均通过接口暴露，便于二期替换。

---

## 4. 分期路线图

| 阶段 | 主题 | 主要内容 | 状态 |
|---|---|---|---|
| Phase 0 | 基线梳理 | 通读全部代码、输出差距清单 | 已完成 |
| Phase 1 | 核心可靠性与安全 | JWT/PBKDF2、账号 SPI、MySQL 消息存储、幂等、5 个 Handler 修复、健康/指标、配置模板、单元测试 | 已完成 |
| Phase 2 | 可靠投递增强 | cmd=21 ACK、cmd=23 已读回执、序号去重窗口、在线超时重发、离线 ACK 后才删除 | 已完成 |
| Phase 3 | 治理与可观测 | Prometheus 文本端点、Micrometer 可选桥接、慢查询与连接池监控、限流熔断、优雅停机、配置热加载 | 已完成 |
| Phase 4 | 规模化演进 | 独立网关层、连接分片、一致性哈希路由、跨节点消息总线（Redis/Kafka/Pulsar/local）、多机房标签 | 已完成 |

---

## 5. 一期实现清单（代码映射）

### 5.1 新增配置对象

| 文件 | 说明 |
|---|---|
| `jim-server/.../config/SecurityConfig.java` | 鉴权模式、JWT 密钥/签发者/有效期、密码迭代次数、AccountStore 持有者 |
| `jim-server/.../config/PersistenceConfig.java` | JDBC 开关/URL/账号/密码、ReliableMessageStore 持有者 |

`ImServerConfig` 增加 `securityConfig`、`persistenceConfig` 字段与 Builder 方法；`PropertyImServerConfigBuilder` 从 `jim.properties` 装载。

### 5.2 安全

| 文件 | 说明 |
|---|---|
| `security/PasswordHasher.java` | PBKDF2WithHmacSHA256 + 随机盐 + 常量时间校验，格式 `pbkdf2$iter$salt$hash` |
| `security/JwtTokenProvider.java` | 纯 JDK HMAC-SHA256 JWT（header/payload/signature），校验签名、过期、签发者 |
| `security/Account.java` | 账号模型 |
| `security/AccountStore.java` | 账号存储 SPI |
| `security/JdbcAccountStore.java` | MySQL 账号实现 |
| `processor/login/JwtLoginProcessor.java` | 替换 demo 的 `LoginCmdProcessor`：密码登录 / token 登录，签发 JWT |
| `security/AccountSeedTool.java` | 命令行生成密码哈希 / 初始化 MySQL 账号 |

`AuthReqHandler` 在 `jwt` 模式下真实校验 token；`simple` 模式保留旧回显行为。

### 5.3 可靠消息

| 文件 | 说明 |
|---|---|
| `store/ReliableMessageStore.java` | `save/exists/enqueue/offline/confirm/history` SPI |
| `store/JdbcMessageStore.java` | MySQL 实现：`INSERT IGNORE` 幂等、离线队列表、历史分页 |
| `processor/chat/JdbcReliableChatProcessor.java` | 覆盖异步处理：持久化 + 离线写扩散 + 业务钩子 |

`MessageReqHandler` 在 JDBC 模式下优先走 `ReliableMessageStore`，否则保持 Redis 原路径。

### 5.4 健壮性修复

| 文件 | 修复点 |
|---|---|
| `ChatReqHandler` | 先判空再 `toByte()`；队列空保护 |
| `HandshakeReqHandler` | 仅 WS 会话才强转 `WsSessionContext`，TCP 传 null |
| `LoginReqHandler` | 失败不再继续绑定；使用返回的 `LoginRespBody`；不打印密码；支持 `user` 回填 |
| `UserReqHandler` | 用归一化 `type` 变量判断状态码，避免 null 拆箱 |
| `MessageReqHandler` | body/type 判空，offset/count 默认值与上限 |
| `PropertyImServerConfigBuilder` | 读取 `jim.ssl` |
| demo `DemoWsHandshakeProcessor` | 非 HTTP 握手包直接返回，避免 TCP 路径 NPE |

### 5.5 可观测与运维

| 文件 | 说明 |
|---|---|
| `metrics/MetricsRegistry.java` | 轻量并发计数器与快照 |
| `protocol/http/api/HttpApiController.java` | 新增 `health()`：`GET /api/health`（复用已有 `/api` 类路径，避免路由冲突） |
| `protocol/http/api/AdminController.java` | `GET /api/admin/metrics` |
| `docs/db/schema.sql` | MySQL 建表脚本 |
| `jim-server-demo/.../config/jim-industrial.properties` | 工业化配置模板 |
| `jim-server/src/test/...` | `PasswordHasherTest`、`JwtTokenProviderTest`、`MetricsRegistryTest` |

---

## 6. 数据模型

见 `docs/db/schema.sql`。三张表：

1. `im_account`：账号、密码哈希、昵称/头像/签名。
2. `im_message`：`msg_id` 唯一，会话/群组维度索引，按 `create_time` 排序。
3. `im_offline_queue`：`(user_id, msg_id)` 主键，保证同一用户不重复投递。

关键约束：

- `msg_id` 由 `ChatKit.toChatBody` 在缺失时生成 UUID；旧客户端不传也能工作。
- 消息体 JSON 存 `content` + `extras`，新增字段不需要改表结构。
- 历史查询使用 `from_id/to_id/group_id + create_time` 索引，分页参数服务端强制上限。

---

## 7. 配置键（全部向后兼容，默认值保持旧行为）

| 键 | 默认 | 说明 |
|---|---|---|
| `jim.security.mode` | `simple` | `simple`=旧行为；`jwt`=启用 JWT 鉴权与账号校验 |
| `jim.security.jwt.secret` | 内置开发密钥 | **生产必须替换**，建议 ≥32 字节随机串 |
| `jim.security.jwt.issuer` | `jim` | JWT `iss` |
| `jim.security.jwt.ttl.seconds` | `7200` | token 有效期 |
| `jim.security.password.iterations` | `120000` | PBKDF2 迭代次数 |
| `jim.store.jdbc.enabled` | `false` | 启用 MySQL 可信存储 |
| `jim.jdbc.url` | 空 | JDBC URL |
| `jim.jdbc.user` / `jim.jdbc.password` | 空 | 数据库账号 |
| `jim.ssl` | `off` | 本次修复为真正生效 |

### 7.1 二期配置键（全部默认关闭）

| 键 | 默认 | 说明 |
|---|---|---|
| `jim.reliable.enabled` | `false` | 可靠投递总开关；关闭时 cmd 21/23 返回失败，不影响老客户端 |
| `jim.reliable.ack.enabled` | `false` | 启用 cmd=21 ACK；收到 ACK 才删除 `im_offline_queue` 记录 |
| `jim.reliable.offline.ackDelete.enabled` | `false` | 离线消息改为 ACK 后删除；与 `ack.enabled` 同时使用 |
| `jim.reliable.ack.window.seconds` | `300` | ACK 等待/序号去重窗口 |
| `jim.reliable.retry.enabled` | `false` | 启用在线消息 ACK 超时重发 worker |
| `jim.reliable.retry.interval.ms` | `3000` | 重发间隔 |
| `jim.reliable.retry.maxAttempts` | `3` | 最大重发次数；耗尽后转为离线队列 |
| `jim.reliable.readReceipt.enabled` | `false` | 启用 cmd=23 已读回执，写入 `im_message_read` |

### 7.2 三期配置键（全部默认关闭）

| 键 | 默认 | 说明 |
|---|---|---|
| `jim.metrics.enabled` | `false` | 指标门面总开关；关闭时不影响旧计数器 |
| `jim.metrics.prometheus.enabled` | `false` | 开启 `GET /api/admin/prometheus` 的 Prometheus 文本输出 |
| `jim.metrics.micrometer.enabled` | `false` | classpath 有 micrometer-core 时镜像到 Micrometer 全局注册表，否则安全降级 |
| `jim.metrics.slowQuery.enabled` | `false` | 记录 SQL 耗时超过阈值的慢查询 |
| `jim.metrics.slowQuery.thresholdMs` | `1000` | 慢查询阈值 |
| `jim.governance.rateLimit.enabled` | `false` | 命令级限流，key 为 `tcp.<cmd>`/`ws.<cmd>`/`http.<path>` |
| `jim.governance.rateLimit.permitsPerSecond` | `50` | 每个 key 的每秒令牌数 |
| `jim.governance.circuitBreaker.enabled` | `false` | TCP/WS/HTTP/SQL 三态熔断 |
| `jim.governance.circuitBreaker.failureThreshold` | `5` | 连续失败阈值 |
| `jim.governance.circuitBreaker.openMs` | `30000` | OPEN 冷却时间 |
| `jim.graceful.enabled` | `false` | JVM 退出前先关闭连接并等待排空 |
| `jim.graceful.timeoutMs` | `30000` | 排空超时 |
| `jim.config.reload.enabled` | `false` | 轮询配置文件并刷新轻量开关 |
| `jim.config.reload.file` | `config/jim.properties` | 热加载文件路径 |
| `jim.config.reload.intervalMs` | `5000` | 轮询间隔（最小 1000ms） |
| `jim.pool.enabled` | `false` | 启用内置 JDBC 连接池，关闭时仍为 DriverManager 直连 |
| `jim.pool.maxActive` / `minIdle` | `8` / `0` | 连接池容量 |
| `jim.pool.maxWaitMillis` | `5000` | 借连接超时 |
| `jim.pool.validationQuery` | 空 | 连接校验 SQL；留空只检查 `isClosed()` |

### 7.3 四期配置键（全部默认关闭）

| 键 | 默认 | 说明 |
|---|---|---|
| `jim.gateway.enabled` | `false` | 独立网关模式；仅在消息总线可用时生效，否则自动回退 |
| `jim.sharding.enabled` | `false` | 按 shardKey 做一致性哈希归属过滤 |
| `jim.sharding.virtualNodes` | `160` | 每个真实节点的虚拟节点数 |
| `jim.sharding.nodeId` | 空 | 本机节点 ID；留空使用框架生成的 clientId |
| `jim.sharding.nodes` | 空 | 逗号分隔节点列表；留空只把本机加入哈希环 |
| `jim.cluster.bus.enabled` | `false` | 启用跨节点消息总线并替代一期 Redis topic 广播 |
| `jim.cluster.bus.type` | `redis` | `redis`/`kafka`/`pulsar`/`local` |
| `jim.cluster.bus.topic` | `jim-cluster-bus` | 总线 topic |
| `jim.cluster.bus.properties` | 空 | Kafka/Pulsar 外部属性文件；缺失时按内置默认值处理 |
| `jim.zone.id` | 空 | 本机房标签 |
| `jim.zone.preferLocal` | `false` | 为 true 时忽略其他 zone 的消息 |

---

## 8. 认证与消息流程

### 8.1 登录

```
客户端 cmd=5(userId/password 或 token)
  -> LoginReqHandler
  -> JwtLoginProcessor.doLogin
       token 模式: JwtTokenProvider.verify -> AccountStore.findByUserId
       密码模式: AccountStore.findByUsername -> PasswordHasher.verify
  -> LoginRespBody(code=10007, token=JWT, user=...)
  -> LoginReqHandler.bindUser / initGroup
```

兼容点：旧 demo 的 `LoginServiceProcessor` 仍可继续使用；仅当 `jim.security.mode=jwt` 时才替换。

### 8.2 聊天

```
cmd=11
  -> ChatReqHandler 补齐 from/id/createTime、判空
  -> 异步队列 -> JdbcReliableChatProcessor
       INSERT IGNORE im_message（幂等）
       私聊/群聊按在线状态写 im_offline_queue
  -> 在线则 live send，离线返回 C10001
```

`cmd=19` 拉取离线/历史：

```
JDBC 开启 -> ReliableMessageStore.offline/history -> UserMessageData -> 读后 confirm 离线
JDBC 关闭 -> 原 MessageHelper(Redis) 路径
```

---

## 9. 可观测与验收

### 9.1 新增 HTTP 接口

- `GET /api/health` → `{"status":"UP","version":"..."}`
- `GET /api/admin/metrics` → 计数器 JSON 快照（chat/login/auth 等）
- `GET /api/admin/prometheus` → Prometheus 文本 exposition；默认关闭时返回说明文本，不影响路由注册

三个接口均为**新增路由**，不影响既有 `/api/message/send` 等。

### 9.2 一期验收标准

1. `mvn -Dmaven.test.skip=false test` 单元测试通过。
2. `jim.security.mode=simple` + 原 demo：登录、WS 聊天、HTTP 发消息、Web 页面与传统行为一致。
3. `jim.security.mode=jwt` + MySQL：错误密码返回 `10008`，正确登录返回 JWT；`cmd=3` 携带有效 token 返回 `10009`，无效返回 `10010`。
4. 同一 `msg_id` 重复发送两次，`im_message` 只有一条记录。
5. 接收方离线时消息落 `im_offline_queue`；`cmd=19,type=0` 能取回并最终确认。
6. `GET /api/health` 与 `GET /api/admin/metrics` 可用。

### 9.3 二期验收标准

1. `mvn -Dmaven.test.skip=false -pl jim-server -am test` 全部通过（含 cmd 21/23 协议与去重窗口测试）。
2. 所有 `jim.reliable.*` 保持默认 false 时，启动/登录/WS 聊天/HTTP 发消息与一期完全一致。
3. 打开 `jim.reliable.enabled=true` + `ack.enabled=true` + `offline.ackDelete.enabled=true`：
   - `cmd=19,type=0` 拉取离线消息后，`im_offline_queue` 记录仍存在；
   - 客户端发送 `cmd=21`，携带 `userId` 与 `msgIds`，返回 code=10022，记录才被删除。
4. 重复 ACK（相同 `seq`）只处理一次，返回仍为成功。
5. 打开 `retry.enabled=true`：在线接收方不 ACK 时，服务端按 `extras.seq` 重发；超过次数或对方离线后消息转入离线队列。
6. 打开 `readReceipt.enabled=true`：`cmd=23` 成功后 `im_message_read` 有对应记录，返回 code=10024。

### 9.4 三期验收标准

1. 所有三期开关保持默认 false 时，启动、登录、聊天、HTTP API 与二期完全一致。
2. 打开 `jim.metrics.prometheus.enabled=true` 后，`GET /api/admin/prometheus` 返回 `# TYPE`/计数行；Gauge 包含 `jim_db_pool_active`，SQL Summary 包含 `_count/_sum/_max`。
3. 打开 `jim.metrics.slowQuery.enabled=true` 且阈值调低后，慢 SQL 写入 `jim_sql_slow_query_total` 并打印警告日志。
4. 打开 `jim.governance.rateLimit.enabled=true` 并压低 permits，`tcp.<cmd>`/`http.<path>` 超额请求被拒绝并计入 `jim_governance_rate_limited_total`。
5. 打开 `jim.governance.circuitBreaker.enabled=true` 后，连续失败达到阈值时入口快速失败，冷却后半开放行探测请求。
6. 打开 `jim.graceful.enabled=true` 后，进程退出时先关闭连接并等待排空，超时才强制停机。
7. 打开 `jim.config.reload.enabled=true` 并修改配置后，轻量治理开关在不重启的情况下刷新；数据源与总线不被重建。

### 9.5 四期验收标准

1. 所有四期开关保持默认 false 时，仍使用一期 `RedisCluster` topic 广播，cmd 1～20 与线格式不变。
2. `jim.cluster.bus.enabled=true` 时，`ImClusterVO` 被转换为 `MessageEnvelope`，经 Redis/Kafka/Pulsar/local 总线发布；接收端重建 `ImPacket` 并保留 `fromCluster=true`。
3. 打开 `jim.sharding.enabled=true` 后，同一 shardKey 恒定映射到同一节点；节点增删仅迁移部分键。
4. 打开 `jim.gateway.enabled=true` 且总线可用时，网关不再本地落库/投递，聊天消息经总线交给属主节点持久化与分发；总线不可用时自动回退单机模式。
5. 配置 `jim.zone.id` 且 `jim.zone.preferLocal=true` 时，仅处理本机房消息，跨机房消息计入 `jim_bus_zone_ignored_total`。

---

## 10. 构建与测试命令

> 环境要求：本项目使用 JDK 8 内部 API（`jim-core` 的 `DynamicEnumUtil` 依赖 `sun.reflect.ConstructorAccessor/FieldAccessor`），
> 在 JDK 9+ 上无法编译。请使用 **JDK 8** 执行下列命令（`JAVA_HOME` 指向 JDK 8）。

```bash
# 初始化数据库
mysql -u root -p < docs/db/schema.sql

# 单元测试（父 POM 默认 maven.test.skip=true，必须显式覆盖）
mvn -Dmaven.test.skip=false -pl jim-server -am test

# 打包
mvn clean package -Dmaven.test.skip=true

# 运行 demo（切换工业化配置）
cd jim-server-demo
cp src/main/resources/config/jim.properties src/main/resources/config/jim.properties.bak
cp src/main/resources/config/jim-industrial.properties src/main/resources/config/jim.properties
cd ..
mvn clean package -Dmaven.test.skip=true
mvn dependency:copy-dependencies -pl jim-server-demo -DoutputDirectory=jim-server-demo/build/lib
cp jim-server-demo/target/*.jar jim-server-demo/build/lib/
cp -r jim-server-demo/target/classes/config jim-server-demo/build/config
cd jim-server-demo/build
java -cp .:lib/* org.jim.server.demo.ImServerDemoStart
```

> 注：项目不是 Spring Boot；`startup.sh` 中的主类 `org.jim.site.ImSiteServerStart` 已过时，请按上面的命令显式指定 `org.jim.server.demo.ImServerDemoStart`，或在 IDE 中直接运行其 `main` 方法。

---

## 11. 各阶段已解决与剩余限制

### 11.1 已解决

1. 离线消息默认仍是「拉取即确认」；打开 `jim.reliable.offline.ackDelete.enabled` 后改为严格 ACK，客户端 cmd=21 确认后才删除离线队列记录。
2. 新增 cmd=21 ACK / cmd=23 已读回执，均默认关闭；老客户端与 cmd 1~20 不受影响。
3. 新增应用层 `extras.seq`、序号去重窗口、在线超时重发；重试耗尽或对方离线时转入离线队列。
4. 已读回执写入独立表 `im_message_read`，不改 `im_message` 结构。

### 11.2 剩余限制

1. 内置连接池（`SimpleConnectionPool`）已提供，也可注入 Druid/HikariCP DataSource；默认仍为 DriverManager 直连。
2. 指标以进程内累加为主，Prometheus 文本端点直接暴露进程内快照；Micrometer 为可选镜像，不持久化历史数据。
3. Redis/Kafka/Pulsar/local 消息总线 SPI 已提供；Kafka/Pulsar 客户端不强制依赖，需业务自行加入对应 jar。
4. 分片按 userId/groupId/channelId 的 shardKey 路由；节点成员列表来自静态配置，尚未接注册中心自动发现。
5. Java 客户端 SDK 尚未内置自动 ACK；当前需要业务客户端显式发送 cmd=21/23。
6. 群聊在线消息未做逐成员 ACK 重发；当前只对私聊做在线重发，群聊仍依赖离线队列兜底。
7. 消息撤回、好友/群组管理、推送、文件服务与 JWT 密钥轮换仍不在本期范围。

---

## 12. 回滚策略

- 配置回滚：`jim.security.mode=simple`、`jim.store.jdbc.enabled=false`、所有 `jim.reliable.*=false`、`jim.metrics.*`/`jim.governance.*`/`jim.graceful.*`/`jim.config.reload.*`/`jim.pool.*`/`jim.gateway.*`/`jim.sharding.*`/`jim.cluster.bus.*`/`jim.zone.*` 保持默认即可逐阶段回到基线行为。
- 代码回滚：各阶段新增类彼此独立，按阶段回退时删除对应新增类并还原该阶段修改的文件即可；修改 `jim.properties` 是先行的无代码回滚方式。
- 数据回滚：DB 表为新增表，不修改 Redis key 结构；可独立 drop。
