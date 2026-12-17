# SpendSense AI — Smart AI-Powered Expense Tracker

> **"Don't just track money. Let AI understand your spending."**

SpendSense AI is a full-stack personal finance web application built for college students and young professionals. It combines a Spring Boot + MySQL REST backend with a responsive dark-navy/purple fintech frontend (with light mode toggle), Indian Rupee (₹) support, OCR + Gemini receipt scanning, data-grounded AI chatbot, future spending projections, savings challenges, subscription leak detection, emotional spending analysis, group expense splitting, and an explainable financial health score.

---

## Project Structure

```text
AI Smart expense tracker/
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/spendsense/
│       │   ├── config/          # WebConfig, DataSeeder
│       │   ├── controller/      # REST API controllers
│       │   ├── dto/             # Request/Response records with Bean Validation
│       │   ├── entity/          # 10 JPA entities mapped to MySQL tables
│       │   ├── exception/       # GlobalExceptionHandler & ApiError
│       │   ├── repository/      # Spring Data JPA repositories
│       │   ├── security/        # JWT auth filter, JwtService, SecurityConfig
│       │   └── service/         # Business logic, GeminiClient, OCR, Splitter, Alerts
│       ├── main/resources/
│       │   └── application.properties
│       └── test/
│           ├── java/com/spendsense/
│           └── resources/application-test.properties
├── database/
│   └── schema.sql               # MySQL 8.0 DDL + default categories seed
├── frontend/
│   ├── index.html               # Landing page
│   ├── login.html               # Sign in + Forgot/Reset password
│   ├── register.html            # User registration
│   ├── dashboard.html           # Main KPIs, Chart.js analytics, predictor, health score
│   ├── transactions.html        # CRUD, search, filters, emotional spending detector
│   ├── receipt-scanner.html     # Tesseract.js OCR + AI extraction + confirmation
│   ├── savings.html             # Savings challenges, budgets, subscription detector
│   ├── chatbot.html             # SpendSense AI Assistant
│   ├── groups.html              # Group expense splitter & simplified settlements
│   ├── profile.html             # Profile, password change, health breakdown, alerts
│   ├── css/styles.css
│   ├── js/
│   └── assets/logo.svg
├── .env.example
└── README.md
```

---

## Prerequisites

- **Java JDK 21+** (tested with JDK 26 compiling Java 21 bytecode via Maven `--release 21`)
- **Apache Maven 3.9+**
- **MySQL Server 8.0** running on `localhost:3306`
- **Google Gemini API Key** (optional for fallback mode, recommended for full AI Vision receipt parsing and conversational AI insights)

---

## 1. MySQL Database Setup

1. Ensure your MySQL 8.0 service (`MySQL80`) is running.
2. Run the schema script (or let Spring Boot auto-create the `spendsense_ai` database on startup via `createDatabaseIfNotExist=true`):

```powershell
& "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" -u root -p < database\schema.sql
```

---

## 2. Environment Variables Setup

Set the required credentials and API key in your terminal before running the backend (never commit secrets or expose `GEMINI_API_KEY` in frontend JavaScript):

**Windows PowerShell:**
```powershell
$env:DB_URL="jdbc:mysql://localhost:3306/spendsense_ai?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Kolkata"
$env:DB_USERNAME="root"
$env:DB_PASSWORD="your_mysql_password"
$env:JWT_SECRET="replace_with_a_strong_random_secret_at_least_32_characters"
$env:GEMINI_API_KEY="your_gemini_api_key"
```

**macOS / Linux (Bash):**
```bash
export DB_URL="jdbc:mysql://localhost:3306/spendsense_ai?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Kolkata"
export DB_USERNAME="root"
export DB_PASSWORD="your_mysql_password"
export JWT_SECRET="replace_with_a_strong_random_secret_at_least_32_characters"
export GEMINI_API_KEY="your_gemini_api_key"
```

---

## 3. Running the Backend & Frontend

Spring Boot serves the REST API (`/api/**`) **and** the static frontend (`frontend/`) on `http://localhost:8080`.

```powershell
cd backend
mvn spring-boot:run
```

Then open your browser to:
- **App URL**: `http://localhost:8080/`

*(Optional)* If you serve `frontend/` separately (e.g. VS Code Live Server on port `5500`), `frontend/js/api.js` automatically targets `http://localhost:8080/api` and CORS is pre-configured in `SecurityConfig`.

---

## Deploying to Vercel (Frontend) + Cloud Host (Backend)

The repository includes a root [vercel.json](vercel.json) (`"outputDirectory": "frontend"`) so Vercel serves `frontend/index.html` and all pages without a `404: NOT_FOUND` error.

Because Vercel hosts the static frontend while **Java Spring Boot + MySQL** run separately (e.g. on **Render**, **Railway**, **Fly.io**, or a VPS):
1. Deploy `backend/` with your `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `GEMINI_API_KEY`, and `CORS_ALLOWED_ORIGINS=https://your-app.vercel.app` (or `https://*.vercel.app`).
2. Open your Vercel URL once with `?api=https://your-backend-domain/api` (saved automatically in browser storage), or add a proxy rewrite in `vercel.json` forwarding `/api/(.*)` to your backend URL.

---

## 4. Running Automated Tests

The test suite uses Spring Boot MockMvc + Spring Security Test + H2 (in MySQL compatibility mode) to verify authentication, per-user isolation, CRUD, receipt scanning confirmation, AI grounding, savings/budgets, subscriptions, emotional insights, group splitting math, health score, and notifications:

```powershell
cd backend
mvn test
```

---

## 5. REST API Documentation

All endpoints under `/api/**` (except `/api/health` and `/api/auth/**`) require `Authorization: Bearer <jwt_token>`.

### Authentication & Profile
| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/health` | Service & Gemini configuration health check |
| `POST` | `/api/auth/register` | Register user & return JWT |
| `POST` | `/api/auth/login` | Authenticate user & return JWT |
| `POST` | `/api/auth/logout` | Stateless logout confirmation |
| `POST` | `/api/auth/forgot-password` | Generate 30-min password reset token |
| `POST` | `/api/auth/reset-password` | Reset password with token |
| `GET` | `/api/profile` | Get authenticated user's profile |
| `PUT` | `/api/profile` | Update profile & monthly goals |
| `PUT` | `/api/profile/password` | Change password |

### Transactions, Categories & Dashboard
| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/categories` | List default + user categories |
| `GET` | `/api/transactions` | List/search/filter (`type`, `category`, `startDate`, `endDate`, `keyword`) |
| `GET` | `/api/transactions/{id}` | Get single transaction (owner only) |
| `POST` | `/api/transactions` | Create expense or income |
| `PUT` | `/api/transactions/{id}` | Update transaction (owner only) |
| `DELETE` | `/api/transactions/{id}` | Delete transaction (owner only) |
| `GET` | `/api/dashboard/overview` | Monthly totals, budget progress, category breakdown, weekly/monthly charts |

### AI Receipt Scanner, Chatbot & Predictor
| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/receipts/scan` | Multipart image + `ocrText`; extracts fields without auto-saving |
| `POST` | `/api/receipts/confirm` | Saves user-confirmed receipt transaction to MySQL |
| `GET` | `/api/ai/predict` | Month-end spending estimate, expected balance, trend & comparison series |
| `POST` | `/api/ai/chat` | SpendSense AI Assistant strictly grounded in user's DB data |

### Savings, Budgets, Subscriptions, Insights, Groups & Notifications
| Method | Endpoint | Description |
|---|---|---|
| `GET` / `POST` | `/api/savings` | List or create savings goals |
| `POST` | `/api/savings/{id}/contribute` | Add savings contribution |
| `DELETE` | `/api/savings/{id}` | Delete savings goal |
| `GET` | `/api/savings/suggestions` | Daily challenges & personalized suggestions |
| `GET` / `POST` | `/api/budgets` | List or upsert monthly overall/category budgets |
| `DELETE` | `/api/budgets/{id}` | Delete a budget |
| `GET` | `/api/subscriptions` | Detect recurring charges & list subscriptions |
| `PUT` | `/api/subscriptions/{id}/status` | Confirm or dismiss a detected subscription |
| `GET` | `/api/insights/emotional` | Emotional spending breakdown & supportive insights |
| `GET` | `/api/insights/health-score` | Explainable 0–100 financial health score (not a credit score) |
| `GET` / `POST` | `/api/groups` | List or create shared expense groups |
| `GET` | `/api/groups/{groupId}` | Group details, balances, and simplified settlements |
| `POST` | `/api/groups/{groupId}/members` | Add a member to a group |
| `POST` | `/api/groups/{groupId}/expenses` | Record shared expense or settlement |
| `GET` | `/api/notifications` | Evaluate & list alerts |
| `PUT` | `/api/notifications/{id}/read` | Mark single alert read |
| `PUT` | `/api/notifications/read-all` | Mark all alerts read |
