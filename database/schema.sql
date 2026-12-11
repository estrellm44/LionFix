-- Enforce relationships between tables on this database connection.
PRAGMA foreign_keys = ON;


-- Store account details shared by students, staff, and administrators.
CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY,
    name TEXT NOT NULL,
    email TEXT NOT NULL COLLATE NOCASE UNIQUE,
    password_hash TEXT,

    role TEXT NOT NULL
        CHECK (role IN ('Student', 'Staff', 'Administrator')),

    active INTEGER NOT NULL DEFAULT 1
        CHECK (active IN (0, 1))
);


-- Store the departments that handle campus reports.
CREATE TABLE IF NOT EXISTS departments (
    id INTEGER PRIMARY KEY,
    name TEXT NOT NULL COLLATE NOCASE UNIQUE
);


-- Store details specific to staff members.
CREATE TABLE IF NOT EXISTS staff_members (
    user_id INTEGER PRIMARY KEY,
    department_id INTEGER,

    available INTEGER NOT NULL DEFAULT 1
        CHECK (available IN (0, 1)),

    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (department_id) REFERENCES departments(id)
);


-- Store campus locations that reports can reference.
CREATE TABLE IF NOT EXISTS locations (
    id INTEGER PRIMARY KEY,
    campus TEXT NOT NULL,
    building TEXT NOT NULL,
    specific_location TEXT NOT NULL,

    UNIQUE (campus, building, specific_location)
);


-- Store categories separately so more can be added later.
CREATE TABLE IF NOT EXISTS categories (
    id INTEGER PRIMARY KEY,
    name TEXT NOT NULL COLLATE NOCASE UNIQUE,

    active INTEGER NOT NULL DEFAULT 1
        CHECK (active IN (0, 1))
);


-- Add the initial categories without duplicating existing names.
INSERT INTO categories (name)
VALUES
    ('Maintenance'),
    ('Technology'),
    ('Safety'),
    ('Other')
ON CONFLICT(name) DO NOTHING;


-- Store submitted issues and their current classification and status.
CREATE TABLE IF NOT EXISTS issue_reports (
    id INTEGER PRIMARY KEY,
    student_id INTEGER NOT NULL,
    location_id INTEGER NOT NULL,

    description TEXT NOT NULL,
    additional_comments TEXT,

    observed_at TEXT NOT NULL,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%d %H:%M', 'now')),
    updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%d %H:%M', 'now')),

    -- Preserve the student's choice separately from the final decision.
    student_category_id INTEGER NOT NULL,
    final_category_id INTEGER,

    priority TEXT
        CHECK (priority IN ('Low', 'Medium', 'High')),

    status TEXT NOT NULL DEFAULT 'Submitted'
        CHECK (status IN (
            'Submitted',
            'Pending',
            'Assigned',
            'In Progress',
            'Resolved',
            'Closed'
        )),

    department_id INTEGER,
    resolution_note TEXT,

    classifier_needs_review INTEGER NOT NULL DEFAULT 1
        CHECK (classifier_needs_review IN (0, 1)),

    FOREIGN KEY (student_id) REFERENCES users(id),
    FOREIGN KEY (location_id) REFERENCES locations(id),
    FOREIGN KEY (student_category_id) REFERENCES categories(id),
    FOREIGN KEY (final_category_id) REFERENCES categories(id),
    FOREIGN KEY (department_id) REFERENCES departments(id)
);

-- Record current and previous staff assignments.
CREATE TABLE IF NOT EXISTS assignments (
    id INTEGER PRIMARY KEY,
    issue_report_id INTEGER NOT NULL,
    staff_user_id INTEGER NOT NULL,
    assigned_by INTEGER NOT NULL,

    assigned_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at TEXT,

    FOREIGN KEY (issue_report_id) REFERENCES issue_reports(id),
    FOREIGN KEY (staff_user_id) REFERENCES staff_members(user_id),
    FOREIGN KEY (assigned_by) REFERENCES users(id)
);


-- Allow only one current assignment per report.
CREATE UNIQUE INDEX IF NOT EXISTS one_current_assignment_per_report
    ON assignments(issue_report_id)
    WHERE ended_at IS NULL;


-- Store updates and questions attached to a report.
CREATE TABLE IF NOT EXISTS messages (
    id INTEGER PRIMARY KEY,
    issue_report_id INTEGER NOT NULL,
    author_id INTEGER NOT NULL,

    type TEXT NOT NULL
        CHECK (type IN ('update', 'inquiry')),

    body TEXT NOT NULL
        CHECK (length(trim(body)) > 0),

    needs_reply INTEGER NOT NULL DEFAULT 0
        CHECK (needs_reply IN (0, 1)),

    posted_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (issue_report_id) REFERENCES issue_reports(id),
    FOREIGN KEY (author_id) REFERENCES users(id),

    -- Only inquiries can require a reply.
    CHECK (type = 'inquiry' OR needs_reply = 0)
);


-- Keep each reply connected to its original inquiry.
CREATE TABLE IF NOT EXISTS message_replies (
    id INTEGER PRIMARY KEY,
    message_id INTEGER NOT NULL,
    author_id INTEGER NOT NULL,

    body TEXT NOT NULL
        CHECK (length(trim(body)) > 0),

    posted_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (message_id) REFERENCES messages(id),
    FOREIGN KEY (author_id) REFERENCES users(id)
);


-- Store notifications for individual users.
CREATE TABLE IF NOT EXISTS notifications (
    id INTEGER PRIMARY KEY,
    recipient_id INTEGER NOT NULL,
    issue_report_id INTEGER NOT NULL,

    body TEXT NOT NULL
        CHECK (length(trim(body)) > 0),

    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    -- NULL means the notification has not been read.
    read_at TEXT,

    FOREIGN KEY (recipient_id) REFERENCES users(id),
    FOREIGN KEY (issue_report_id) REFERENCES issue_reports(id)
);


-- Store information about the optional photo attached to a report.
CREATE TABLE IF NOT EXISTS attachments (
    id INTEGER PRIMARY KEY,

    -- Each report can have at most one photo.
    issue_report_id INTEGER NOT NULL UNIQUE,

    original_filename TEXT NOT NULL,
    storage_key TEXT NOT NULL UNIQUE,

    mime_type TEXT NOT NULL
        CHECK (mime_type IN ('image/jpeg', 'image/png')),

    -- Limit the photo to 10 × 1024 × 1024 bytes.
    size_bytes INTEGER NOT NULL
        CHECK (size_bytes > 0 AND size_bytes <= 10485760),

    uploaded_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (issue_report_id) REFERENCES issue_reports(id)
);


-- Track possible duplicate pairs without merging their reports.
CREATE TABLE IF NOT EXISTS duplicate_candidates (
    id INTEGER PRIMARY KEY,
    issue_report_id INTEGER NOT NULL,
    candidate_report_id INTEGER NOT NULL,

    similarity REAL
        CHECK (similarity >= 0.0 AND similarity <= 1.0),    

    decision TEXT NOT NULL DEFAULT 'Pending'
        CHECK (decision IN ('Pending', 'Confirmed', 'Dismissed')),

    reviewed_by INTEGER,
    reviewed_at TEXT,
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (issue_report_id) REFERENCES issue_reports(id),
    FOREIGN KEY (candidate_report_id) REFERENCES issue_reports(id),
    FOREIGN KEY (reviewed_by) REFERENCES users(id),

    -- Store the smaller report ID first and prevent self-links.
    CHECK (issue_report_id < candidate_report_id),

    -- Store each report pair only once.
    UNIQUE (issue_report_id, candidate_report_id),

    -- Reviewed decisions must identify the reviewer and review time.
    CHECK (
        (
            decision = 'Pending' AND
            reviewed_by IS NULL AND
            reviewed_at IS NULL
        )
        OR
        (
            decision IN ('Confirmed', 'Dismissed') AND
            reviewed_by IS NOT NULL AND
            reviewed_at IS NOT NULL
        )
    )
);


-- Store advisory suggestions separately from final report decisions.
CREATE TABLE IF NOT EXISTS ai_recommendations (
    id INTEGER PRIMARY KEY,
    issue_report_id INTEGER NOT NULL,
    suggested_category_id INTEGER NOT NULL,

    suggested_priority TEXT NOT NULL
        CHECK (suggested_priority IN ('Low', 'Medium', 'High')),

    suggested_department_id INTEGER,
    explanation TEXT,
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (issue_report_id) REFERENCES issue_reports(id),
    FOREIGN KEY (suggested_category_id) REFERENCES categories(id),
    FOREIGN KEY (suggested_department_id) REFERENCES departments(id)
);

-- Resolve confirmed duplicate links to the primary report's progress.
CREATE VIEW IF NOT EXISTS report_progress AS
WITH RECURSIVE
parents AS (
    SELECT
        candidate_report_id AS duplicate_id,
        MIN(issue_report_id) AS primary_id
    FROM duplicate_candidates
    WHERE decision = 'Confirmed'
    GROUP BY candidate_report_id
),
ancestry (report_id, ancestor_id) AS (
    SELECT id, id
    FROM issue_reports

    UNION

    SELECT ancestry.report_id, parents.primary_id
    FROM ancestry
    JOIN parents
        ON parents.duplicate_id = ancestry.ancestor_id
),
roots AS (
    SELECT report_id, MIN(ancestor_id) AS root_id
    FROM ancestry
    GROUP BY report_id
)
SELECT
    roots.report_id,
    CASE
        WHEN roots.root_id <> roots.report_id THEN roots.root_id
        ELSE NULL
    END AS primary_report_id,
    primary_report.status,
    primary_report.updated_at,
    primary_report.resolution_note
FROM roots
JOIN issue_reports AS primary_report
    ON primary_report.id = roots.root_id;

-- Record accepted status changes without replacing previous entries.
CREATE TABLE IF NOT EXISTS status_history (
    id INTEGER PRIMARY KEY,
    issue_report_id INTEGER NOT NULL,
    previous_status TEXT,
    new_status TEXT NOT NULL,
    changed_by INTEGER NOT NULL,
    changed_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (issue_report_id) REFERENCES issue_reports(id),
    FOREIGN KEY (changed_by) REFERENCES users(id),

    CHECK (
        previous_status IS NULL OR previous_status IN (
            'Submitted', 'Pending', 'Assigned',
            'In Progress', 'Resolved', 'Closed'
        )
    ),

    CHECK (
        new_status IN (
            'Submitted', 'Pending', 'Assigned',
            'In Progress', 'Resolved', 'Closed'
        )
    ),

    CHECK (
        previous_status IS NULL OR previous_status <> new_status
    )
);

-- Preserve administrator classification decisions.
CREATE TABLE IF NOT EXISTS classification_history (
    id INTEGER PRIMARY KEY,
    issue_report_id INTEGER NOT NULL,
    category_id INTEGER,
    priority TEXT,
    department_id INTEGER,
    reviewed_by INTEGER NOT NULL,
    reviewed_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    
    source TEXT NOT NULL DEFAULT 'Unknown'
        CHECK (source IN ('AI', 'Manual', 'Unknown')),    

    FOREIGN KEY (issue_report_id) REFERENCES issue_reports(id),
    FOREIGN KEY (category_id) REFERENCES categories(id),
    FOREIGN KEY (department_id) REFERENCES departments(id),
    FOREIGN KEY (reviewed_by) REFERENCES users(id),

    CHECK (priority IN ('Low', 'Medium', 'High'))
);

