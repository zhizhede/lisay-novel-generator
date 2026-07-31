-- Cleanup test data for verify-generation.ps1
-- Removes any prior verification leftovers (chapter_version rows for chapter 9000000000000000003,
--  chapter_outline rows for project 2081796053283635201)

DELETE FROM novel_chapter_version
WHERE chapter_id IN (
    SELECT id FROM novel_chapter WHERE id = 9000000000000000003
);

DELETE FROM novel_chapter_outline
WHERE project_id = 2081796053283635201 AND deleted = 0;

DELETE FROM novel_outline
WHERE id = 7000000000000000001 AND deleted = 0;