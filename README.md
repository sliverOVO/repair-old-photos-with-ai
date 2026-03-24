# 基于 AI 的老旧照片修复系统（Spring Boot + MySQL）

## 1. 项目功能
- 用户登录/注册
- 图片上传
- 豆包 AI 建议生成
- 修复流程执行（模块一全局修复、模块二画质增强、模块三色彩处理）
- 修复结果下载
- 历史记录浏览

## 2. 技术栈
- Spring Boot 3
- Thymeleaf
- MySQL 8
- JPA (Hibernate)

## 3. 快速启动
1) 新建数据库
- 执行 `src/main/resources/db/init.sql`

2) 修改配置
- 编辑 `src/main/resources/application.properties`
  - `spring.datasource.username`
  - `spring.datasource.password`
  - `app.ai.chat-key`（豆包 API Key）

3) 启动 Python 推理服务（新终端）
```bash
cd ai-service
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8001
```

> 真实模型模式需要先准备权重与配置：复制 `ai-service/.env.example` 为系统环境变量（或手工设置），并下载：
> - `RealESRGAN_x4plus.pth`
> - `colorization_deploy_v2.prototxt`
> - `colorization_release_v2.caffemodel`
> - `pts_in_hull.npy`
> - 以及你本地 DeepFillv2 仓库的 `infer.py/config/checkpoint`

4) 启动 Java 项目
```bash
mvn spring-boot:run
```

5) 访问
- [http://localhost:8080/login](http://localhost:8080/login)

## 4. 模块说明
- 模块一：全局修复（DeepFillv2）
- 模块二：画质增强（Real-ESRGAN）
- 模块三：色彩处理（ColorizationGAN）

当前版本已切换为真实模型推理链路：
- `GLOBAL_FIX`：调用本地 DeepFillv2 推理脚本
- `QUALITY_ENHANCE`：Real-ESRGAN（`realesrgan` + `basicsr`）
- `COLORIZE`：OpenCV DNN 色彩模型

## 5. 建议的论文实现描述
- 前端上传后，系统先调用豆包问答模型输出修复建议。
- 用户可确认/勾选修复模块。
- 后端按模块串行执行：DeepFillv2 -> Real-ESRGAN -> ColorizationGAN。
- 执行完成后存储结果并提供下载，且将记录持久化到 MySQL。
