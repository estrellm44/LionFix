-- Add fictional sample data for local development.
PRAGMA foreign_keys = ON;

BEGIN TRANSACTION;

-- Departments used by the prototype.
INSERT INTO departments (name)
VALUES
    ('Facilities'),
    ('Technology'),
    ('Campus Safety')
ON CONFLICT(name) DO NOTHING;

-- Three students, three staff members, and one administrator.
INSERT INTO users (name, email, role)
VALUES
    ('Katniss Everdeen', 'katniss@example.com', 'Student'),
    ('Peeta Mellark', 'peeta@example.com', 'Student'),
    ('Rue', 'rue@example.com', 'Student'),

    ('Haymitch Abernathy', 'haymitch@example.com', 'Staff'),
    ('Beetee Latier', 'beetee@example.com', 'Staff'),
    ('Effie Trinket', 'effie@example.com', 'Staff'),

    ('Plutarch Heavensbee', 'plutarch@example.com', 'Administrator')
ON CONFLICT(email) DO NOTHING;

-- Configure passwords only for demo accounts without a password.
-- Local demo password: LionFix-Demo-2026!
-- Preserve any password that has already been configured.
UPDATE users
SET password_hash =
    '{bcrypt}$2a$10$bZ4Nyr85i6yXkq6RTPLJXezlP.zwM4c82OoTi1LbYhmf.i0UXWuqS'
WHERE email IN (
    'katniss@example.com',
    'peeta@example.com',
    'rue@example.com',
    'haymitch@example.com',
    'beetee@example.com',
    'effie@example.com',
    'plutarch@example.com'
)
AND (password_hash IS NULL OR password_hash = '');

-- Connect each staff account to its department.
WITH staff_departments (email, department_name) AS (
    VALUES
        ('haymitch@example.com', 'Facilities'),
        ('beetee@example.com', 'Technology'),
        ('effie@example.com', 'Campus Safety')
)
INSERT INTO staff_members (user_id, department_id, available)
SELECT users.id, departments.id, 1
FROM staff_departments
JOIN users
    ON users.email = staff_departments.email
JOIN departments
    ON departments.name = staff_departments.department_name
WHERE 1
ON CONFLICT(user_id) DO NOTHING;

-- Add a sample campus location.
INSERT INTO locations (campus, building, specific_location)
VALUES ('Main Campus', 'Library', 'Front entrance')
ON CONFLICT(campus, building, specific_location) DO NOTHING;

COMMIT;