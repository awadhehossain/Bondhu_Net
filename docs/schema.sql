-- BondhuNet MySQL schema (for the report).
-- You don't need to run this: Spring Data JPA creates these tables automatically
-- (spring.jpa.hibernate.ddl-auto=update) the first time the app starts.

CREATE DATABASE IF NOT EXISTS bondhunet;
USE bondhunet;

CREATE TABLE users (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  student_id VARCHAR(20) NOT NULL UNIQUE,
  email VARCHAR(150) NOT NULL UNIQUE,          -- university email (must end in uiu.ac.bd)
  phone VARCHAR(20) NOT NULL UNIQUE,           -- +8801XXXXXXXXX; SMS codes go here when the admin picks SMS mode
  full_name VARCHAR(100) NOT NULL,
  department VARCHAR(50),
  batch VARCHAR(10),                           -- digits 4 to 6 of student_id (011221077 -> 221); NULL for staff
  bio VARCHAR(160),                            -- "about" text on the profile
  role ENUM('STUDENT','CR','TEACHER','ADMIN') NOT NULL DEFAULT 'STUDENT',
  requested_role ENUM('STUDENT','CR','TEACHER','ADMIN') NULL,  -- Teacher/CR sign-up waiting for admin approval
  blocked BIT NOT NULL DEFAULT 0,                              -- blocked users can't log in
  block_reason VARCHAR(200),                                   -- chosen by the admin; shown on the login page
  must_change_password BIT NOT NULL DEFAULT 0,                 -- admin gave a temporary password; new one at next login
  password_hash VARCHAR(100) NOT NULL,
  theme ENUM('DARK','LIGHT') NOT NULL DEFAULT 'DARK',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  user_uuid CHAR(36) UNIQUE,                   -- account sync: the same person on every laptop
  origin_node_id CHAR(36),                     -- laptop that made the latest change
  lamport_clock BIGINT NOT NULL DEFAULT 0      -- its Lamport time (newest change wins)
);

-- Two-step verification codes. Only a BCrypt hash is stored, never the code itself.
CREATE TABLE otp_codes (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  email VARCHAR(150) NOT NULL,
  purpose ENUM('REGISTER','LOGIN','RESET_PASSWORD','CHANGE_PHONE') NOT NULL,
  code_hash VARCHAR(100) NOT NULL,
  expires_at DATETIME NOT NULL,
  attempts INT NOT NULL DEFAULT 0,
  consumed BOOLEAN NOT NULL DEFAULT FALSE,
  created_at DATETIME NOT NULL,
  INDEX idx_otp_email_purpose (email, purpose)
);

CREATE TABLE channels (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(50) NOT NULL UNIQUE,
  description VARCHAR(200),
  is_private BOOLEAN NOT NULL DEFAULT FALSE,
  join_code CHAR(6),
  created_by BIGINT,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  -- Phase 3 sync: the name is the same on every laptop; the newest version wins (last writer wins)
  deleted BOOLEAN NOT NULL DEFAULT FALSE,      -- hidden tombstone, so the deletion travels too
  origin_node_id CHAR(36),                     -- laptop that made the latest change
  lamport_clock BIGINT NOT NULL DEFAULT 0,     -- Lamport time of the latest change
  cleared_lamport BIGINT NOT NULL DEFAULT 0,   -- messages up to this time were removed with the channel
  FOREIGN KEY (created_by) REFERENCES users(id)
);

CREATE TABLE channel_members (
  user_id BIGINT NOT NULL,
  channel_id BIGINT NOT NULL,
  joined_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  origin_node_id CHAR(36),                     -- account sync: laptop where they joined
  lamport_clock BIGINT NOT NULL DEFAULT 0,
  PRIMARY KEY (user_id, channel_id),
  FOREIGN KEY (user_id) REFERENCES users(id),
  FOREIGN KEY (channel_id) REFERENCES channels(id)
);

CREATE TABLE messages (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  message_uuid CHAR(36) NOT NULL UNIQUE,      -- same on every node, used to skip duplicates
  channel_id BIGINT NOT NULL,
  author_id BIGINT,                           -- NULL when the author is on another laptop
  author_name VARCHAR(100) NOT NULL,
  author_batch VARCHAR(10),                   -- copied, so synced messages still show batch
  author_uuid CHAR(36),                       -- the author's account ID, links synced messages to the account
  author_role VARCHAR(10),                    -- and role (an admin's message can only be removed by an admin)
  origin_node_id CHAR(36) NOT NULL,
  type ENUM('CHAT','NOTICE') NOT NULL DEFAULT 'CHAT',
  content TEXT NOT NULL,
  lamport_clock BIGINT NOT NULL,
  signature VARCHAR(200),
  verified BOOLEAN NOT NULL DEFAULT FALSE,
  created_at DATETIME NOT NULL,
  received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  -- Phase 3: a removed message stays as a hidden tombstone so the removal travels to every laptop
  deleted BOOLEAN NOT NULL DEFAULT FALSE,
  deleted_at DATETIME,
  deleted_by_name VARCHAR(100),
  deleted_origin_node_id CHAR(36),            -- laptop where it was removed
  deleted_lamport BIGINT,                     -- Lamport time of the removal
  FOREIGN KEY (channel_id) REFERENCES channels(id),
  FOREIGN KEY (author_id) REFERENCES users(id)
);

CREATE TABLE peers (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  node_id CHAR(36) NOT NULL UNIQUE,
  node_name VARCHAR(50) NOT NULL,
  ip_address VARCHAR(45) NOT NULL,
  tcp_port INT NOT NULL,
  last_seen DATETIME NOT NULL,
  status ENUM('ONLINE','OFFLINE') NOT NULL DEFAULT 'ONLINE'
);

-- Settings the admin controls: the login check (auth.mode = CAMPUS_CODE or SMS) and the campus code.
-- Like channels, the newest change wins and travels to the other laptops by sync.
CREATE TABLE app_settings (
  setting_key VARCHAR(40) PRIMARY KEY,         -- auth.mode, auth.campus_code
  setting_value VARCHAR(100) NOT NULL,
  updated_by_name VARCHAR(100),                -- admin who changed it (NULL for the first-start default)
  updated_at DATETIME NOT NULL,
  origin_node_id CHAR(36),                     -- laptop that made the change
  lamport_clock BIGINT NOT NULL DEFAULT 0      -- Lamport time of the change
);

-- Every admin action (approve, block, role change, channel change) and every
-- message removed by a moderator. actor_name is copied so the log survives a deleted user.
CREATE TABLE audit_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  actor_id BIGINT,
  actor_name VARCHAR(100) NOT NULL,
  action VARCHAR(60) NOT NULL,                 -- APPROVE_ROLE, BLOCK_USER, RESET_PASSWORD, SET_CAMPUS_CODE, ...
  details VARCHAR(255),
  created_at DATETIME NOT NULL
);

CREATE TABLE sync_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  peer_node_id CHAR(36) NOT NULL,
  direction ENUM('SENT','RECEIVED') NOT NULL,
  message_count INT NOT NULL,
  started_at DATETIME NOT NULL,
  finished_at DATETIME
);

-- Account sync: a removed account (rejected request) stays removed on every laptop.
CREATE TABLE user_tombstones (
  user_uuid CHAR(36) PRIMARY KEY,
  deleted_at DATETIME NOT NULL,
  origin_node_id CHAR(36),
  lamport_clock BIGINT NOT NULL DEFAULT 0
);

-- Failover login: only the SHA-256 hash of a browser's resume token, shared by sync.
-- With it another laptop asks just the campus code; revoked on logout, block or admin reset.
CREATE TABLE resume_tokens (
  token_hash CHAR(64) PRIMARY KEY,
  user_uuid CHAR(36) NOT NULL,
  created_at DATETIME NOT NULL,
  expires_at DATETIME NOT NULL,
  revoked BIT NOT NULL DEFAULT 0,
  origin_node_id CHAR(36),
  lamport_clock BIGINT NOT NULL DEFAULT 0
);
