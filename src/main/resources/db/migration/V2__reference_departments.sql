-- Reference data: the campus service departments that resolve complaints.
-- These are organisational units, not statistics. Admins can rename, deactivate
-- or add departments from the Department Management page.
INSERT INTO departments (name, code, description) VALUES
 ('Maintenance & Infrastructure', 'MAINT', 'Buildings, classrooms, furniture, civil works'),
 ('IT Services',                  'IT',    'Internet, Wi-Fi, lab computers, campus software'),
 ('Electrical',                   'ELEC',  'Power, lighting, fans, electrical safety'),
 ('Hostel Office',                'HOSTEL','Hostel rooms, mess and warden matters'),
 ('Library',                      'LIB',   'Library services, books, reading rooms'),
 ('Water & Sanitation',           'WASH',  'Drinking water, washrooms, cleaning'),
 ('Transport Office',             'TRANS', 'College buses, routes and timings'),
 ('Academic Affairs',             'ACAD',  'Laboratories, timetables and academic facilities');
