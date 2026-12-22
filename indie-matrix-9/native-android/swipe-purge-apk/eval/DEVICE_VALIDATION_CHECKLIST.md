# SwipePurge 真机验收清单（`PENDING_DEVICE_VALIDATION`）

> 只有以下所有项目均在目标真机上实测通过并归档快照（存放于仓库外部 `/tmp/` 或内部验收盘）后，才可将 `PENDING_DEVICE_VALIDATION` 改为 `PASS`。

## 1. 环境与离线合规
- [ ] `bash eval/device_validation.sh preflight` 输出 `PREFLIGHT_OK`，记录机型、Android API、ABI 与总内存
- [ ] `bash eval/device_validation.sh install <apk>` 输出 `INSTALL_AND_PERM_AUDIT_OK`（零 `INTERNET` / `ACCESS_NETWORK_STATE`）
- [ ] 飞行模式下完成首屏扫描、连拍对比、截屏护盾与以图搜图

## 2. LiteRT 推理、内存与温控
- [ ] 运行充电空闲后台深度索引 1 轮，采集 `bash eval/device_validation.sh perf-snapshot`
- [ ] 无 `FATAL EXCEPTION`、无 OOM、无连续 `BITMAP_DECODE_FAILED` 异常风暴
- [ ] 记录单张 MobileNetV3-Small 推理耗时与 `meminfo.txt` PSS 峰值

## 3. >5000 媒体库分页、高水位追赶与断点恢复（SP-04）
- [ ] 真实/测试相册超过 5000 项，执行首轮全量分页后 `db-inspect` 确认 `passCompleted=1`、`permissionScope=FULL`
- [ ] 一次性新增 100+ 张图片并再次触发后台索引，确认全部增量被发现且历史决策零丢失
- [ ] `db-inspect` 核验 `KEPT` / `FAVORITE` / `TRASHED` 与手动锁 `userProtectionOverride=1` 完整保留

## 4. Android 13 / 14 权限状态机与部分重选（SP-08 / R-05）
- [ ] 验证全部 7 态：`NONE`、`PARTIAL_USER_SELECTED`、`IMAGES_ONLY`、`VIDEOS_ONLY`、`FULL_IMAGES_PARTIAL_VIDEOS`、`FULL_VIDEOS_PARTIAL_IMAGES`、`FULL_ALL`
- [ ] Android 14 `PARTIAL` 模式下切至系统设置增删勾选照片后回前台（`ON_RESUME`），确认无需权限布尔变化即自动刷新列表
- [ ] 撤销全部权限后回前台，确认安全切回沙盒演示模式且不崩溃

## 5. OCR 集中防线与安全回收站 E2E（SP-07 / MediaStore）
- [ ] 发票/证件截屏与模糊/空白截屏无法被批量清理按钮移入待删回收站，且顶部提示跳过数量
- [ ] 详情弹窗手动加锁后重扫与重进 App，锁定状态持久化保留
- [ ] `createTrashRequest`（API 30+ `SAFE_TRASH_30D`）弹窗确认删除后，照片进入系统「最近删除」且可正常恢复

## 6. Room 升级无损迁移（SP-06）
- [ ] 从旧版本（v4 或 v6）覆盖安装 v7 APK，执行 `bash eval/device_validation.sh db-inspect`
- [ ] 确认 `sqlite_user_version=7` 且历史决策、手动锁无丢失
