#!/bin/sh
set -eu

LANGFUSE_BASE_URL="${LANGFUSE_BASE_URL:-http://langfuse:3000}"
LANGFUSE_DB_HOST="${LANGFUSE_DB_HOST:-langfuse-db}"
LANGFUSE_DB_PORT="${LANGFUSE_DB_PORT:-5432}"
LANGFUSE_DB_NAME="${LANGFUSE_DB_NAME:-langfuse}"
LANGFUSE_DB_USER="${LANGFUSE_DB_USER:-langfuse}"
LANGFUSE_DB_PASSWORD="${LANGFUSE_DB_PASSWORD:-langfuse}"

LANGFUSE_ADMIN_EMAIL="${LANGFUSE_ADMIN_EMAIL:-admin@admin.com}"
LANGFUSE_ADMIN_NAME="${LANGFUSE_ADMIN_NAME:-admin}"
LANGFUSE_ADMIN_PASSWORD="${LANGFUSE_ADMIN_PASSWORD:-admin}"
LANGFUSE_ORGANIZATION_NAME="${LANGFUSE_ORGANIZATION_NAME:-FileManagement}"
LANGFUSE_PROJECT_NAME="${LANGFUSE_PROJECT_NAME:-AiTracing}"

LANGFUSE_PUBLIC_KEY=pk-lf-35b19bfe31f54278844d7350
LANGFUSE_SECRET_KEY=sk-lf-f3c7f35b1d664f2fab7b0e6f3e7efc61

export PGPASSWORD="$LANGFUSE_DB_PASSWORD"

echo "[langfuse-bootstrap] Waiting for LOCAL Langfuse stack readiness (DB first)..."

echo "[langfuse-bootstrap] Waiting for LOCAL Langfuse DB ${LANGFUSE_DB_HOST}:${LANGFUSE_DB_PORT}/${LANGFUSE_DB_NAME} ..."
for i in $(seq 1 60); do
  if psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -c "SELECT 1" >/dev/null 2>&1; then
    echo "[langfuse-bootstrap] Langfuse DB is reachable."
    break
  fi
  if [ "$i" -eq 60 ]; then
    echo "[langfuse-bootstrap] ERROR: Langfuse DB did not become reachable in time."
    exit 1
  fi
  sleep 2
done

psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -v ON_ERROR_STOP=1 -c "CREATE EXTENSION IF NOT EXISTS pgcrypto;" >/dev/null

echo "[langfuse-bootstrap] Creating admin user, organization, project, memberships and API key..."

USER_ID="$(psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -tA -c "SELECT id FROM users WHERE email='${LANGFUSE_ADMIN_EMAIL}' LIMIT 1;")"
if [ -z "$USER_ID" ]; then
  USER_ID="user_$(cat /proc/sys/kernel/random/uuid | tr -d '-')"
  psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -v ON_ERROR_STOP=1 -c "
    INSERT INTO users (id, name, email, password, admin, email_verified)
    VALUES ('${USER_ID}', '${LANGFUSE_ADMIN_NAME}', '${LANGFUSE_ADMIN_EMAIL}', crypt('${LANGFUSE_ADMIN_PASSWORD}', gen_salt('bf', 12)), true, NOW());
  "
else
  psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -v ON_ERROR_STOP=1 -c "
    UPDATE users
    SET name='${LANGFUSE_ADMIN_NAME}',
        password=crypt('${LANGFUSE_ADMIN_PASSWORD}', gen_salt('bf', 12)),
        admin=true,
        email_verified=COALESCE(email_verified, NOW())
    WHERE id='${USER_ID}';
  "
fi

ORG_ID="$(psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -tA -c "SELECT id FROM organizations WHERE name='${LANGFUSE_ORGANIZATION_NAME}' LIMIT 1;")"
if [ -z "$ORG_ID" ]; then
  ORG_ID="org_$(cat /proc/sys/kernel/random/uuid | tr -d '-')"
  psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -v ON_ERROR_STOP=1 -c "
    INSERT INTO organizations (id, name)
    VALUES ('${ORG_ID}', '${LANGFUSE_ORGANIZATION_NAME}');
  "
fi

PROJECT_ID="$(psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -tA -c "SELECT id FROM projects WHERE name='${LANGFUSE_PROJECT_NAME}' AND org_id='${ORG_ID}' LIMIT 1;")"
if [ -z "$PROJECT_ID" ]; then
  PROJECT_ID="project_$(cat /proc/sys/kernel/random/uuid | tr -d '-')"
  psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -v ON_ERROR_STOP=1 -c "
    INSERT INTO projects (id, name, org_id)
    VALUES ('${PROJECT_ID}', '${LANGFUSE_PROJECT_NAME}', '${ORG_ID}');
  "
fi

ORG_MEMBERSHIP_ID="orgm_$(cat /proc/sys/kernel/random/uuid | tr -d '-')"
psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -v ON_ERROR_STOP=1 -c "
  INSERT INTO organization_memberships (id, org_id, user_id, role)
  VALUES ('${ORG_MEMBERSHIP_ID}', '${ORG_ID}', '${USER_ID}', 'OWNER')
  ON CONFLICT (org_id, user_id) DO UPDATE SET role='OWNER', updated_at=NOW();
"

psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -v ON_ERROR_STOP=1 -c "
  INSERT INTO project_memberships (project_id, user_id, org_membership_id, role)
  VALUES ('${PROJECT_ID}', '${USER_ID}',
    (SELECT id FROM organization_memberships WHERE org_id='${ORG_ID}' AND user_id='${USER_ID}'),
    'ADMIN')
  ON CONFLICT (project_id, user_id) DO UPDATE SET
    role='ADMIN',
    org_membership_id=(SELECT id FROM organization_memberships WHERE org_id='${ORG_ID}' AND user_id='${USER_ID}'),
    updated_at=NOW();
"

EXISTING_PUB="$(psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -tA -c "SELECT public_key FROM api_keys WHERE project_id='${PROJECT_ID}' ORDER BY created_at DESC LIMIT 1;")"

if [ -n "$EXISTING_PUB" ]; then
  FINAL_PUBLIC_KEY="$EXISTING_PUB"
  FINAL_SECRET_KEY="${LANGFUSE_SECRET_KEY:-already-created-(secret-not-recoverable)}"
else
  HASHED_SECRET_KEY="$(psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -tA -c "SELECT crypt('${LANGFUSE_SECRET_KEY}', gen_salt('bf', 12));")"
  FAST_HASHED_SECRET_KEY="$(psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -tA -c "SELECT encode(digest('${LANGFUSE_SECRET_KEY}', 'sha256'), 'hex');")"

  API_KEY_ID="api_$(cat /proc/sys/kernel/random/uuid | tr -d '-')"
  psql -h "$LANGFUSE_DB_HOST" -p "$LANGFUSE_DB_PORT" -U "$LANGFUSE_DB_USER" -d "$LANGFUSE_DB_NAME" -v ON_ERROR_STOP=1 -c "
    INSERT INTO api_keys (id, public_key, hashed_secret_key, fast_hashed_secret_key, display_secret_key, project_id, note)
    VALUES ('${API_KEY_ID}', '${LANGFUSE_PUBLIC_KEY}', '${HASHED_SECRET_KEY}', '${FAST_HASHED_SECRET_KEY}', '${LANGFUSE_SECRET_KEY}', '${PROJECT_ID}', 'bootstrap auto-generated key');
  "

  FINAL_PUBLIC_KEY="$LANGFUSE_PUBLIC_KEY"
  FINAL_SECRET_KEY="$LANGFUSE_SECRET_KEY"
fi

echo "[langfuse-bootstrap] Bootstrap completed on local DB (API validation skipped in postgres image)."

echo ""
echo "========== LANGFUSE CONFIG (LOCAL) =========="
echo "LANGFUSE_BASE_URL=http://localhost:3000"
echo "LANGFUSE_PUBLIC_KEY=${FINAL_PUBLIC_KEY}"
echo "LANGFUSE_SECRET_KEY=${FINAL_SECRET_KEY}"
echo "LANGFUSE_ORGANIZATION=${LANGFUSE_ORGANIZATION_NAME}"
echo "LANGFUSE_PROJECT=${LANGFUSE_PROJECT_NAME}"
echo "============================================="
