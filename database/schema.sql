-- SpendSense AI MySQL 8.0 Schema
CREATE DATABASE IF NOT EXISTS spendsense_ai
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE spendsense_ai;

-- 1. Users
CREATE TABLE IF NOT EXISTS users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    full_name VARCHAR(100) NOT NULL,
    email VARCHAR(150) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    monthly_income_goal DECIMAL(12,2) DEFAULT 0.00,
    monthly_budget_limit DECIMAL(12,2) DEFAULT 0.00,
    currency VARCHAR(10) NOT NULL DEFAULT 'INR',
    user_role VARCHAR(40) NOT NULL DEFAULT 'STUDENT',
    reset_token VARCHAR(120) NULL,
    reset_token_expiry DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

-- 2. Categories (global defaults + optional user-specific custom categories)
CREATE TABLE IF NOT EXISTS categories (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NULL,
    name VARCHAR(60) NOT NULL,
    type VARCHAR(20) NOT NULL DEFAULT 'EXPENSE',
    icon VARCHAR(40) NULL,
    color VARCHAR(20) NULL,
    is_essential BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_categories_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

-- 3. Transactions (Expenses & Income)
CREATE TABLE IF NOT EXISTS transactions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    category_id BIGINT NULL,
    category_name VARCHAR(60) NOT NULL,
    type VARCHAR(20) NOT NULL, -- INCOME or EXPENSE
    amount DECIMAL(12,2) NOT NULL,
    merchant VARCHAR(120) NULL,
    description VARCHAR(255) NULL,
    transaction_date DATE NOT NULL,
    emotion_tag VARCHAR(30) NULL, -- NEED, WANT, EMERGENCY, IMPULSE
    is_recurring BOOLEAN NOT NULL DEFAULT FALSE,
    receipt_scanned BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_transactions_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_transactions_category FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE SET NULL,
    INDEX idx_transactions_user_date (user_id, transaction_date),
    INDEX idx_transactions_user_cat (user_id, category_name)
);

-- 4. Budgets (monthly overall + per category)
CREATE TABLE IF NOT EXISTS budgets (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    category_id BIGINT NULL,
    category_name VARCHAR(60) NOT NULL DEFAULT 'OVERALL',
    budget_month INT NOT NULL,
    budget_year INT NOT NULL,
    amount_limit DECIMAL(12,2) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_budgets_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_budgets_category FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE SET NULL,
    UNIQUE KEY uk_user_budget_period (user_id, category_name, budget_month, budget_year)
);

-- 5. Savings Goals
CREATE TABLE IF NOT EXISTS savings_goals (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    target_amount DECIMAL(12,2) NOT NULL,
    current_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    target_date DATE NOT NULL,
    daily_challenge_note VARCHAR(255) NULL,
    status VARCHAR(25) NOT NULL DEFAULT 'ACTIVE', -- ACTIVE, COMPLETED, PAUSED
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_savings_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

-- 6. Subscriptions
CREATE TABLE IF NOT EXISTS subscriptions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    billing_frequency VARCHAR(25) NOT NULL DEFAULT 'MONTHLY', -- WEEKLY, MONTHLY, QUARTERLY, YEARLY
    estimated_monthly_cost DECIMAL(12,2) NOT NULL,
    last_detected_date DATE NULL,
    next_expected_date DATE NULL,
    status VARCHAR(25) NOT NULL DEFAULT 'DETECTED', -- DETECTED, CONFIRMED, DISMISSED
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_subscriptions_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

-- 7. Groups (for Group Expense Splitter)
CREATE TABLE IF NOT EXISTS expense_groups (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    created_by_user_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_groups_creator FOREIGN KEY (created_by_user_id) REFERENCES users(id) ON DELETE CASCADE
);

-- 8. Group Members
CREATE TABLE IF NOT EXISTS group_members (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    member_email VARCHAR(150) NULL,
    linked_user_id BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_group_members_group FOREIGN KEY (group_id) REFERENCES expense_groups(id) ON DELETE CASCADE,
    CONSTRAINT fk_group_members_user FOREIGN KEY (linked_user_id) REFERENCES users(id) ON DELETE SET NULL
);

-- 9. Group Expenses
CREATE TABLE IF NOT EXISTS group_expenses (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    paid_by_member_id BIGINT NOT NULL,
    title VARCHAR(150) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    expense_date DATE NOT NULL,
    participant_member_ids VARCHAR(500) NOT NULL, -- comma-separated member IDs
    is_settlement BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_group_expenses_group FOREIGN KEY (group_id) REFERENCES expense_groups(id) ON DELETE CASCADE,
    CONSTRAINT fk_group_expenses_payer FOREIGN KEY (paid_by_member_id) REFERENCES group_members(id) ON DELETE CASCADE
);

-- 10. Notifications
CREATE TABLE IF NOT EXISTS notifications (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    alert_type VARCHAR(40) NOT NULL, -- BUDGET_EXCEEDED, UNUSUAL_SPENDING, SAVINGS_MILESTONE, HIGH_CATEGORY, RECURRING_DUE
    title VARCHAR(120) NOT NULL,
    message VARCHAR(500) NOT NULL,
    severity VARCHAR(20) NOT NULL DEFAULT 'INFO', -- INFO, WARNING, ALERT, SUCCESS
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    alert_key VARCHAR(120) NULL, -- deduplication key per period
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_notifications_user_read (user_id, is_read)
);

-- Seed default categories
INSERT INTO categories (user_id, name, type, icon, color, is_essential)
SELECT NULL, 'Food', 'EXPENSE', 'utensils', '#f97316', TRUE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND name = 'Food');

INSERT INTO categories (user_id, name, type, icon, color, is_essential)
SELECT NULL, 'Travel', 'EXPENSE', 'car', '#06b6d4', TRUE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND name = 'Travel');

INSERT INTO categories (user_id, name, type, icon, color, is_essential)
SELECT NULL, 'Shopping', 'EXPENSE', 'shopping-bag', '#ec4899', FALSE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND name = 'Shopping');

INSERT INTO categories (user_id, name, type, icon, color, is_essential)
SELECT NULL, 'Education', 'EXPENSE', 'graduation-cap', '#8b5cf6', TRUE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND name = 'Education');

INSERT INTO categories (user_id, name, type, icon, color, is_essential)
SELECT NULL, 'Entertainment', 'EXPENSE', 'film', '#a855f7', FALSE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND name = 'Entertainment');

INSERT INTO categories (user_id, name, type, icon, color, is_essential)
SELECT NULL, 'Healthcare', 'EXPENSE', 'heart-pulse', '#10b981', TRUE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND name = 'Healthcare');

INSERT INTO categories (user_id, name, type, icon, color, is_essential)
SELECT NULL, 'Bills', 'EXPENSE', 'receipt', '#3b82f6', TRUE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND name = 'Bills');

INSERT INTO categories (user_id, name, type, icon, color, is_essential)
SELECT NULL, 'Other', 'EXPENSE', 'circle-dot', '#64748b', FALSE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND name = 'Other');

INSERT INTO categories (user_id, name, type, icon, color, is_essential)
SELECT NULL, 'Salary / Allowance', 'INCOME', 'wallet', '#22c55e', TRUE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND name = 'Salary / Allowance');
