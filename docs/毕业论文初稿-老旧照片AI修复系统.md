# 老旧照片 AI 修复系统的设计与实现（毕业论文初稿）

## 摘要
针对老旧照片常见的划痕、褶皱、白斑、模糊、低对比度与色彩退化问题，本文设计并实现了一套“Web 前端 + Java 后端 + Python 图像处理服务 + 大模型能力接入”的老旧照片智能修复系统。系统采用 Spring Boot 构建业务层与数据层，使用 Thymeleaf 构建可视化页面，借助 FastAPI 封装图像分析与修复算法，并通过外部多模态模型接口完成 AI 驱动的最终修复图生成。  
系统支持用户注册登录、图片上传、问题分析、修复建议生成、自动修复执行、历史记录查询与结果下载。实现中结合了传统图像处理算法（如 inpaint、CLAHE、去噪、白斑填充）与大模型提示词约束机制，在保证“基于原图修复”的前提下提升结果可用性。  
实验与功能验证结果表明，该系统能够稳定完成常见退化照片的自动修复流程，具备可扩展性与工程落地价值。

**关键词**：老旧照片修复；Spring Boot；FastAPI；多模态模型；图像增强；人机协同

---

## Abstract
This thesis presents the design and implementation of an AI-based old photo restoration system, targeting common degradations such as scratches, wrinkles, white spots, blur, low contrast, and color fading. The system adopts a hybrid architecture consisting of a Java web backend, a Python image-processing microservice, and external multimodal model APIs for final restoration generation.  
Core functions include account management, photo upload, issue analysis, intelligent suggestion generation, automatic restoration, history tracking, and result download. The implementation combines classical image processing techniques with model-guided prompting to ensure restoration is performed on top of the original image while preserving identity and composition.  
The implemented system demonstrates stable end-to-end performance and practical engineering feasibility.

**Key Words**: old photo restoration, Spring Boot, FastAPI, multimodal model, image enhancement

---

## 第一章 绪论

### 1.1 研究背景与意义
纸质老照片长期受保存环境影响，常出现褪色、划痕、折痕、霉斑和局部缺损。传统修复依赖人工且成本高、周期长。随着深度学习与多模态大模型技术发展，面向“低门槛、可视化、可自动化”的数字修复系统具有明显应用价值。

### 1.2 研究目标
本课题目标是实现一套完整工程系统，而非单一算法：
- 提供用户可直接使用的 Web 修复平台；
- 形成“上传-分析-建议-修复-下载”闭环；
- 在传统算法与云端 AI 模型之间形成可扩展协作机制；
- 保证修复结果基于原图，不改变人物身份与构图。

### 1.3 论文结构
- 第1章：绪论  
- 第2章：需求分析  
- 第3章：系统总体设计  
- 第4章：数据库设计  
- 第5章：系统实现  
- 第6章：测试与结果分析  
- 第7章：总结与展望

---

## 第二章 需求分析

### 2.1 功能需求
1. 用户注册/登录/退出；  
2. 上传老照片并自动分析问题；  
3. 生成 AI 修复建议并推荐修复模块；  
4. 执行修复并自动返回 AI 最终修复图；  
5. 展示原图与修复图对比；  
6. 下载修复结果；  
7. 查询历史记录。

### 2.2 非功能需求
- **可用性**：页面中文化、流程简单；
- **性能**：支持 20MB 以内图片上传与处理；
- **可靠性**：接口失败重试、异常提示；
- **安全性**：密码 BCrypt 哈希存储，API Key 以环境变量注入；
- **可维护性**：前后端分层，Java 与 Python 服务解耦。

### 2.3 角色与用例分析
系统角色主要为普通用户（注册用户），管理员功能本期未实现。

```mermaid
graph LR
U[用户] --> UC1[注册]
U --> UC2[登录]
U --> UC3[上传照片]
U --> UC4[查看AI建议]
U --> UC5[执行自动修复]
U --> UC6[查看修复结果]
U --> UC7[下载修复图]
U --> UC8[查看历史记录]
U --> UC9[退出登录]
```

---

## 第三章 系统总体设计

### 3.1 总体架构
系统采用分层与微服务混合架构：
- 表现层：Thymeleaf + CSS；
- 业务层：Spring Boot Service；
- 数据层：Spring Data JPA + MySQL；
- 图像处理层：FastAPI + OpenCV + Real-ESRGAN/回退算法；
- 外部 AI 层：对话模型（建议生成）+ 图像模型（最终修复）。

```mermaid
graph TB
Browser[浏览器] --> Controller[Spring Controller]
Controller --> Service[业务服务层]
Service --> Repo[JPA Repository]
Repo --> DB[(MySQL)]
Service --> Py[Python FastAPI]
Py --> CV[OpenCV/增强算法]
Service --> AIChat[对话模型API]
Service --> AIDraw[图像编辑模型API]
```

### 3.2 功能层次图

```mermaid
graph TD
S[老旧照片AI修复系统]
S --> A[用户与权限]
A --> A1[注册]
A --> A2[登录]
A --> A3[退出]
S --> B[照片修复业务]
B --> B1[上传照片]
B --> B2[问题分析]
B --> B3[建议生成]
B --> B4[自动修复执行]
B --> B5[结果预览与下载]
S --> C[历史与管理]
C --> C1[历史记录查询]
C --> C2[状态跟踪]
S --> D[外部能力接入]
D --> D1[Python推理服务]
D --> D2[聊天建议模型]
D --> D3[图像修复模型]
```

### 3.3 核心流程
1. 用户上传图片，系统保存原图路径；  
2. Python `/analyze` 返回问题列表；  
3. 对话模型生成“图片不足+建议修改”；  
4. 后端按建议推荐修复模块；  
5. 先执行本地 pipeline（可选模块：GLOBAL_FIX、QUALITY_ENHANCE、COLORIZE）；  
6. 自动调用图像模型生成最终 AI 修复图并覆盖结果路径；  
7. 页面展示原图与最终修复图，支持下载与历史追溯。

---

## 第四章 数据库设计

### 4.1 ER 图

```mermaid
erDiagram
APP_USER ||--o{ PHOTO_RECORD : owns
APP_USER {
  BIGINT id PK
  VARCHAR username UK
  VARCHAR password_hash
  VARCHAR nickname
  DATETIME created_at
}
PHOTO_RECORD {
  BIGINT id PK
  BIGINT user_id FK
  VARCHAR original_filename
  VARCHAR original_path
  VARCHAR repaired_path
  VARCHAR ai_reference_path
  TEXT ai_suggestion
  VARCHAR status
  TEXT applied_modules
  DATETIME created_at
  DATETIME completed_at
}
```

### 4.2 数据库表结构图（逻辑）

#### 表1 `app_user`
| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK, AUTO_INCREMENT | 用户主键 |
| username | VARCHAR(50) | NOT NULL, UNIQUE | 登录名 |
| password_hash | VARCHAR(200) | NOT NULL | BCrypt 密码哈希 |
| nickname | VARCHAR(50) | NOT NULL | 昵称 |
| created_at | DATETIME | NOT NULL | 创建时间 |

#### 表2 `photo_record`
| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK, AUTO_INCREMENT | 记录主键 |
| user_id | BIGINT | FK, NOT NULL | 所属用户 |
| original_filename | VARCHAR(255) | NOT NULL | 原文件名 |
| original_path | VARCHAR(500) | NOT NULL | 原图存储路径 |
| repaired_path | VARCHAR(500) | NULL | 修复图路径 |
| ai_reference_path | VARCHAR(500) | NULL | AI参考路径（当前流程可空） |
| ai_suggestion | TEXT | NULL | AI建议文本 |
| status | VARCHAR(20) | NOT NULL | 任务状态 |
| applied_modules | TEXT | NULL | 实际修复模块 |
| created_at | DATETIME | NOT NULL | 创建时间 |
| completed_at | DATETIME | NULL | 完成时间 |

### 4.3 关键 DDL（可放附录）
```sql
CREATE TABLE app_user (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  username VARCHAR(50) NOT NULL UNIQUE,
  password_hash VARCHAR(200) NOT NULL,
  nickname VARCHAR(50) NOT NULL,
  created_at DATETIME NOT NULL
);

CREATE TABLE photo_record (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  original_filename VARCHAR(255) NOT NULL,
  original_path VARCHAR(500) NOT NULL,
  repaired_path VARCHAR(500),
  ai_reference_path VARCHAR(500),
  ai_suggestion TEXT,
  status VARCHAR(20) NOT NULL,
  applied_modules TEXT,
  created_at DATETIME NOT NULL,
  completed_at DATETIME,
  CONSTRAINT fk_photo_user FOREIGN KEY (user_id) REFERENCES app_user(id)
);
```

---

## 第五章 系统实现

### 5.1 用户认证模块
- 控制器：`AuthController`  
- 服务：`AuthService`  
- 数据访问：`AppUserRepository`  
- 关键点：注册前校验重名，密码采用 `BCryptPasswordEncoder` 加密，登录成功后写入 Session（`LOGIN_USER`）。

### 5.2 修复任务模块
- 控制器：`RepairController`
- 服务：`RepairService`
- 实体：`PhotoRecord`
- 关键状态：`UPLOADED`、`ANALYZED`、`PROCESSING`、`COMPLETED`、`FAILED`
- 关键流程：上传后分析与建议；执行修复后自动触发 AI 最终出图；结果页直接展示 AI 修复图。

### 5.3 Python 图像服务模块
Python FastAPI 提供三个核心接口：
- `/analyze`：问题检测（模糊、对比度、褶皱、饱和度等）；
- `/pipeline`：本地修复流水线；
- `/guided-edit`：按建议执行局部/全局增强。

关键算法点：
- 白斑区域自动检测与修复（`auto_fill_white_regions`）；
- 褶皱划痕多尺度检测与双阶段 inpaint（`remove_creases_and_scratches`）；
- 白点二次清理（`clean_white_spots`）；
- 输出可见变化保障（`ensure_visible_change`）。

### 5.4 外部模型接入模块
- 建议模型服务：`DoubaoAiService`（chat 接口）；
- 图像模型服务：`DoubaoDrawService`（支持 Ark 与 DashScope 请求格式分支）；
- 通过 `app.ai.draw-url` 自动识别平台并组装对应请求体；
- 统一做响应解析（URL/Base64）与重试处理。

### 5.5 前端页面实现
页面模板主要包括：
- `login.html`、`register.html`、`dashboard.html`
- `repair-confirm.html`、`repair-result.html`、`history.html`
  
本项目已完成中文文案统一与响应式卡片化布局，结果页当前只保留“原图 + AI修复后预览”。

---

## 第六章 系统测试与结果分析

### 6.1 测试环境
- OS：Windows 10/11  
- JDK：17  
- Maven：3.8+  
- Python：3.11  
- MySQL：8.x  
- 后端：Spring Boot 3.3.5  
- 图像服务：FastAPI + OpenCV + Real-ESRGAN

### 6.2 功能测试用例（示例）
| 编号 | 测试项 | 输入 | 预期结果 |
|---|---|---|---|
| T1 | 用户注册 | 新用户名 | 注册成功，写入 `app_user` |
| T2 | 用户登录 | 正确账号密码 | 跳转仪表盘 |
| T3 | 上传分析 | 老照片样本 | 生成建议并进入确认页 |
| T4 | 自动修复 | 勾选模块执行 | 返回 AI 修复图并可下载 |
| T5 | 历史记录 | 查看历史 | 正确显示多条记录 |
| T6 | 异常处理 | 无效模型/Key | 页面提示错误信息 |

### 6.3 效果分析
- 对轻中度划痕、白点、低对比度样本修复效果明显；
- 面部区域通过保护策略降低“修坏”风险；
- 当云端模型可用时，最终图可保持较高视觉一致性；
- 局限：重度缺损区域仍存在细节不可逆问题，对外部模型权限较敏感。

---

## 第七章 总结与展望

### 7.1 总结
本文完成了一个可运行、可演示、可扩展的老旧照片 AI 修复系统，实现了从账号管理到修复出图的端到端业务闭环。系统采用“传统图像算法 + 大模型能力接入”的组合策略，既保证工程可控性，也提升了最终修复质量。

### 7.2 展望
1. 引入任务队列与异步回调，提升并发处理能力；  
2. 增加批量修复与模板化风格控制；  
3. 引入客观图像质量评价指标（PSNR/SSIM/LPIPS）；  
4. 完善多模型路由与动态降级策略；  
5. 增加管理员端、审计日志与权限分级。

---

## 参考文献（示例，可按学校格式调整）
1. Goodfellow I, Bengio Y, Courville A. *Deep Learning*. MIT Press, 2016.  
2. Spring Team. Spring Boot Reference Documentation.  
3. OpenCV Documentation.  
4. FastAPI Documentation.  
5. 相关多模态图像生成/编辑平台官方 API 文档（方舟、DashScope）。

---

## 附录 A：项目运行说明（简版）
```powershell
# 1) Python 服务
cd "C:\Users\21408\Desktop\repair old photo with AI\ai-service"
.\.venv\Scripts\Activate.ps1
uvicorn app.main:app --host 127.0.0.1 --port 8001

# 2) Java 服务
cd "C:\Users\21408\Desktop\repair old photo with AI"
$env:APP_AI_CHAT_KEY="你的key"
$env:APP_AI_DRAW_KEY="你的key"
mvn spring-boot:run
```

