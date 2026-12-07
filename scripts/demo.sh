#!/usr/bin/env bash
# RoomBook live demo: walks through every requirement against the running app.
#
#   docker compose up -d --build      # app + Postgres
#   scripts/demo.sh                   # press Enter to advance each step
#   scripts/demo.sh 7                 # start at step 7
#   DEMO_AUTO=1 scripts/demo.sh       # no pauses (rehearsal)
#
# Each run creates its own rooms (names end in a run id), so it can be repeated without clashes.
# Reads credentials from .env and never prints them.
set -uo pipefail

cd "$(dirname "$0")/.."
set -a; . ./.env; set +a

BASE=${BASE:-http://localhost:8081}
ADMIN="$ROOMBOOK_ADMIN_USERNAME:$ROOMBOOK_ADMIN_PASSWORD"
USER="$ROOMBOOK_USER_USERNAME:$ROOMBOOK_USER_PASSWORD"
RUN=$(date +%H%M%S)
DAY=2030-01-07                      # a Monday, in the future, inside business hours below
START_AT=${1:-1}

bold=$'\e[1m'; dim=$'\e[2m'; cyan=$'\e[36m'; green=$'\e[32m'; red=$'\e[31m'; yellow=$'\e[33m'; off=$'\e[0m'
STEP=0

step() {   # step "title" "what to say"
    STEP=$((STEP + 1))
    [ "$STEP" -lt "$START_AT" ] && return
    printf '\n%s━━━ %d. %s ━━━%s\n' "$bold$cyan" "$STEP" "$1" "$off"
    [ -n "${2:-}" ] && printf '%s%s%s\n' "$dim" "$2" "$off"
}

pause() {
    [ -n "${DEMO_AUTO:-}" ] && return
    read -rp "${dim}[Enter]${off} " _
}

skip() { [ "$STEP" -lt "$START_AT" ]; }

# call <who> <METHOD> <path> [json] [expected-status]  → prints status + pretty body; sets $BODY and $CODE
call() {
    local who=$1 method=$2 path=$3 data=${4:-} expect=${5:-} creds=() label
    case $who in
        admin) creds=(-u "$ADMIN"); label="as ADMIN" ;;
        user)  creds=(-u "$USER");  label="as USER" ;;
        *)     label="no login" ;;
    esac
    printf '%s$ %s %s%s %s(%s)%s\n' "$yellow" "$method" "$path" "${data:+  $data}" "$dim" "$label" "$off"
    local out
    if [ -n "$data" ]; then
        out=$(curl -s -i "${creds[@]}" -X "$method" "$BASE$path" -H 'Content-Type: application/json' -d "$data")
    else
        out=$(curl -s -i "${creds[@]}" -X "$method" "$BASE$path")
    fi
    CODE=$(printf '%s' "$out" | head -1 | awk '{print $2}')
    BODY=$(printf '%s' "$out" | sed '1,/^\r\{0,1\}$/d')
    local colour=$green; [ "${CODE:0:1}" != 2 ] && colour=$red
    printf '%s→ %s%s' "$bold$colour" "$CODE" "$off"
    local location; location=$(printf '%s' "$out" | grep -i '^location:' | tr -d '\r')
    [ -n "$location" ] && printf '   %s' "$location"
    [ -n "$expect" ] && { [ "$CODE" = "$expect" ] && printf '   %s✔ expected %s%s' "$green" "$expect" "$off" || printf '   %s✘ expected %s%s' "$red" "$expect" "$off"; }
    echo
    [ -n "$BODY" ] && printf '%s' "$BODY" | jq -C . 2>/dev/null | head -${LINES_MAX:-25}
}

booking() {   # booking <roomId> <organiser> <title> <HH:MM start> <HH:MM end>
    printf '{"roomId":%s,"organiser":"%s","title":"%s","start":"%sT%s:00","end":"%sT%s:00"}' "$1" "$2" "$3" "$DAY" "$4" "$DAY" "$5"
}

# ─────────────────────────────────────────────────────────────────────────────
step "Health and docs" "/actuator/health is public (UP/DOWN only); details need a login. Swagger UI: $BASE/swagger-ui.html"
if ! skip; then
    call anon GET /actuator/health "" 200
    LINES_MAX=12 call user GET /actuator/health "" 200
    pause
fi

step "Security: HTTP Basic, two roles" "No login → 401 with WWW-Authenticate. USER can book; only ADMIN manages rooms (403). Errors are ProblemDetail."
if ! skip; then
    call anon GET /rooms "" 401
    call user POST /rooms '{"name":"Nope","capacity":4}' 403
    pause
fi

step "Rooms: create (201 + Location)" "name, capacity, floor, equipment, active flag"
ROOM=""; ROOM2=""
quiet() { if skip; then "$@" >/dev/null; else "$@"; fi; }   # setup steps always run; print only when shown
quiet call admin POST /rooms "{\"name\":\"Everest-$RUN\",\"capacity\":8,\"floor\":3,\"equipment\":[\"PROJECTOR\",\"WHITEBOARD\"]}" 201
ROOM=$(printf '%s' "$BODY" | jq -r .id)
call admin POST /rooms "{\"name\":\"Kailash-$RUN\",\"capacity\":4,\"floor\":1,\"equipment\":[]}" 201 >/dev/null
ROOM2=$(printf '%s' "$BODY" | jq -r .id)
skip || pause

step "Bean Validation → 400 ProblemDetail with per-field errors" "Same body shape for every error in the app: one @RestControllerAdvice."
if ! skip; then
    call admin POST /rooms '{"name":"","capacity":0}' 400
    call admin POST /rooms "{\"name\":\"Everest-$RUN\",\"capacity\":8}" 409
    pause
fi

step "Rooms: read, update, list with paging and sort"
if ! skip; then
    call user GET "/rooms/$ROOM" "" 200
    call admin PUT "/rooms/$ROOM" "{\"name\":\"Everest-$RUN\",\"capacity\":10,\"floor\":3,\"equipment\":[\"PROJECTOR\",\"WHITEBOARD\",\"TV\"]}" 200
    LINES_MAX=12 call user GET "/rooms?page=0&size=2&sort=capacity,desc" "" 200
    pause
fi

step "Bookings: create (201 + Location)" "Book $DAY 10:00–11:00"
quiet call user POST /bookings "$(booking "$ROOM" alice Standup 10:00 11:00)" 201
B1=$(printf '%s' "$BODY" | jq -r .id)
skip || pause

step "No overlap: half-open intervals [start, end)" "existing.start < new.end AND existing.end > new.start"
if ! skip; then
    call user POST /bookings "$(booking "$ROOM" bob Inside 10:15 10:45)" 409
    call user POST /bookings "$(booking "$ROOM" bob 'Partial left' 09:30 10:30)" 409
    call user POST /bookings "$(booking "$ROOM" bob 'Partial right' 10:30 11:30)" 409
    call user POST /bookings "$(booking "$ROOM" bob Enclosing 09:00 12:00)" 409
    call user POST /bookings "$(booking "$ROOM" bob 'Back-to-back' 11:00 12:00)" 201
    pause
fi

step "Business rules → 400" "15 min – 4 h, within business hours, not in the past (all read from BookingProperties)"
if ! skip; then
    call user POST /bookings "$(booking "$ROOM" bob 'Too short' 13:00 13:05)" 400
    call user POST /bookings "$(booking "$ROOM" bob 'Too long' 09:00 14:00)" 400
    call user POST /bookings "$(booking "$ROOM" bob 'After hours' 18:00 20:00)" 400
    call user POST /bookings '{"roomId":'"$ROOM"',"organiser":"bob","title":"Past","start":"2020-01-06T10:00:00","end":"2020-01-06T11:00:00"}' 400
    pause
fi

step "Cancel = soft delete; a cancelled booking never blocks the slot"
if ! skip; then
    call user POST "/bookings/$B1/cancel" "" 200
    call user POST "/bookings/$B1/cancel" "" 409
    call user POST /bookings "$(booking "$ROOM" carol 'Rebooked slot' 10:00 11:00)" 201
    pause
fi

step "Search: filters by room, date, organiser + paging" "organiser match ignores case"
if ! skip; then
    LINES_MAX=30 call user GET "/bookings?roomId=$ROOM&date=$DAY&organiser=CAROL&page=0&size=5" "" 200
    pause
fi

step "Stretch: find a free room for a time and capacity" "Everest-$RUN (10 seats) is busy 10:00–11:00; Kailash-$RUN has only 4 seats"
if ! skip; then
    ours() { printf '%s' "$BODY" | jq -c --arg run "$RUN" '[.[] | select(.name | endswith("-" + $run)) | {name, capacity}]'; }
    call user GET "/rooms/available?start=${DAY}T10:00:00&end=${DAY}T11:00:00&capacity=4" "" 200 >/dev/null
    printf '   our rooms free 10:00–11:00, ≥4 seats: %s   %s(Everest is busy)%s\n' "$(ours)" "$dim" "$off"
    call user GET "/rooms/available?start=${DAY}T14:00:00&end=${DAY}T15:00:00&capacity=8" "" 200 >/dev/null
    printf '   our rooms free 14:00–15:00, ≥8 seats: %s   %s(Kailash is too small)%s\n' "$(ours)" "$dim" "$off"
    pause
fi

step "Stretch: weekly recurring booking with conflict reporting" "Block week 2 first; the series books weeks 1, 3, 4 and reports week 2"
if ! skip; then
    call user POST /bookings '{"roomId":'"$ROOM"',"organiser":"dave","title":"Blocker","start":"2030-01-14T15:00:00","end":"2030-01-14T16:00:00"}' 201 >/dev/null
    printf '%s(blocked 2030-01-14 15:00–16:00)%s\n' "$dim" "$off"
    call user POST /bookings/weekly '{"roomId":'"$ROOM"',"organiser":"alice","title":"Retro","start":"2030-01-07T15:00:00","end":"2030-01-07T16:00:00","weeks":4}' 201 >/dev/null
    printf '%s' "$BODY" | jq -C '{seriesId, created: [.created[] | .start], conflicts}'
    pause
fi

step "Inactive rooms cannot be booked" "Deactivate = soft delete (PATCH), admin only"
if ! skip; then
    call admin PATCH "/rooms/$ROOM2/deactivate" "" 200
    call user POST /bookings "$(booking "$ROOM2" alice 'Inactive room' 10:00 11:00)" 409
    pause
fi

step "Concurrency: 20 identical requests at the same moment" "Exactly one 201, the rest 409 (room row locked with PESSIMISTIC_WRITE before the overlap check)"
if ! skip; then
    body=$(booking "$ROOM" racer 'Race' 16:00 17:00)
    printf '%s$ 20 × POST /bookings %s (in parallel)%s\n' "$yellow" "$body" "$off"
    seq 20 | xargs -P 20 -I{} curl -s -o /dev/null -w '%{http_code}\n' -u "$USER" -X POST "$BASE/bookings" \
        -H 'Content-Type: application/json' -d "$body" | sort | uniq -c | sed 's/^/   /'
    pause
fi

step "Database backstop: the exclusion constraint" "Even an INSERT that bypasses the app is rejected by PostgreSQL (rolled back, nothing kept)"
if ! skip; then
    docker exec roombook-postgres psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c '\d booking' | grep -A3 -i 'exclude\|booking_no_overlap'
    echo
    docker exec -i roombook-postgres psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=0 2>&1 <<SQL | grep -v '^$'
BEGIN;
INSERT INTO booking (room_id, organiser, title, start_time, end_time, status)
VALUES ($ROOM, 'sql', 'Direct insert', '$DAY 10:30', '$DAY 11:30', 'CONFIRMED');
ROLLBACK;
SQL
    pause
fi

step "Flyway owns the schema (ddl-auto: validate)"
if ! skip; then
    docker exec roombook-postgres psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
        -c 'select version, description, success from flyway_schema_history order by installed_rank'
    pause
fi

step "Docker: multi-stage build, runs as non-root"
if ! skip; then
    grep -nE '^FROM|^USER' Dockerfile
    printf '%s$ docker exec roombook-app id%s\n' "$yellow" "$off"
    docker exec roombook-app id
fi

printf '\n%sDone. Rooms used: Everest-%s (id %s), Kailash-%s (id %s).%s\n' "$bold" "$RUN" "$ROOM" "$RUN" "$ROOM2" "$off"
