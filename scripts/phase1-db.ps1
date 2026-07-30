$ErrorActionPreference = 'Continue'
Write-Host '[sys_client_user test users]'
docker exec pg-vector psql -U postgres -d novel_generator -tA -c "SELECT id, username, nickname, status FROM sys_client_user WHERE deleted=0 ORDER BY id LIMIT 10;"
Write-Host ''
Write-Host '[ai_chat_session stats]'
docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT COUNT(*) AS total_sessions, COUNT(DISTINCT user_id) AS distinct_users FROM ai_chat_session WHERE deleted=0;"
Write-Host '[ai_chat_message stats by role]'
docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT role, COUNT(*) AS cnt FROM ai_chat_message WHERE deleted=0 GROUP BY role ORDER BY role;"
Write-Host '[ai_chat_session schema]'
docker exec pg-vector psql -U postgres -d novel_generator -c "\d ai_chat_session"
Write-Host '[ai_chat_message schema]'
docker exec pg-vector psql -U postgres -d novel_generator -c "\d ai_chat_message"