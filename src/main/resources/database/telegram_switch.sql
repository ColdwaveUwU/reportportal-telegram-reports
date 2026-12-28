/* Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems. */
/* One statement, so all of it is done or nothing. It may be run again, and by several servers at once: they take turns,
   since the database lets two attributes have the same name, which ReportPortal cannot read then. */
DO $$
BEGIN
    LOCK TABLE attribute IN SHARE ROW EXCLUSIVE MODE;

    INSERT INTO attribute (name)
    SELECT 'notifications.telegram.enabled'
    WHERE NOT EXISTS (SELECT 1 FROM attribute WHERE name = 'notifications.telegram.enabled');

    INSERT INTO project_attribute (attribute_id, value, project_id)
    SELECT attribute.id, 'true', project.id
    FROM attribute
    CROSS JOIN project
    WHERE attribute.name = 'notifications.telegram.enabled'
    ON CONFLICT DO NOTHING;
END
$$;
