#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

fixture=$(mktemp -d)
trap 'rm -rf "$fixture"' EXIT
sed -n '/^        run: |$/,$p' .github/workflows/deploy-prod.yml | sed '1d;s/^          //' > "$fixture/run.sh"
bash -n "$fixture/run.sh"

ssh() {
  if [[ "$*" == *mktemp* ]]; then
    mkdir -p "$case_dir/remote"
    printf '%s\n' "$case_dir/remote"
  elif [[ "$*" == *'rm -rf'* ]]; then
    touch "$case_dir/cleanup-attempted"
    if [[ "$scenario" == cleanup_failure ]]; then return 25; fi
    rm -rf "$case_dir/remote"
  else
    printf '%s\n' "$*" > "$case_dir/ssh-args"
    cat > "$case_dir/remote-script"
    if [[ "$scenario" == ssh_failure ]]; then return 24; fi
  fi
}

scp() {
  local argument
  for argument in "$@"; do
    if [[ "$argument" == */actions.env ]]; then
      cp "$argument" "$case_dir/remote/actions.env"
      dirname "$argument" > "$case_dir/local-work"
      cp "$argument" "$case_dir/forwarded.env"
    elif [[ "$argument" == */mysql.env ]]; then
      cp "$argument" "$case_dir/mysql.env"
    fi
  done
  if [[ "$scenario" == scp_failure ]]; then return 23; fi
}
install() {
  # This test covers cleanup; host permission changes are mocked.
  mkdir -p "${@: -1}"
}
export -f ssh scp install

# Compose parses the real workflow-generated file; every input is synthetic.
export DEPLOY_IMAGE=auth-fixture:latest SPRING_PROFILES_ACTIVE=docker REDIS_HOST=fixture REDIS_PASSWORD=fixture
export MYSQL_URL=jdbc:mysql://fixture/auth MYSQL_USERNAME=fixture MYSQL_PASSWORD=fixture
export GATEWAY_URL=https://gateway.example.test BREVO_SENDER_EMAIL=fixture@example.test
export AUTH_LOGIN_JWT_ISSUER=https://auth.example.test AUTH_LOGIN_JWT_AUDIENCE=fixture AUTH_LOGIN_JWT_ACTIVE_KID=fixture
export AUTH_GATEWAY_SHARED_SECRET=fixture BREVO_API_KEY=fixture VERIFICATION_CODE_HMAC_KEY=fixture
unset AUTH_SESSION_INTERNAL_KEY AUTH_SESSION_PREVIOUS_INTERNAL_KEY


for scenario in success scp_failure ssh_failure cleanup_failure missing_key short_key long_key whitespace_key \
  nonascii_key invalid_previous rotation disabled invalid_flag key32 key256 \
  current_trailing_backslash previous_trailing_backslash all_ascii interpolation_token \
  flyway_enabled invalid_mysql_url; do
  case_dir="$fixture/$scenario"
  mkdir -p "$case_dir/home"
  export scenario case_dir
  current_key=synthetic-current-session-key-0000000000
  previous_key=''
  enabled=''
  blocked=false
  flyway=''
  mysql_url=jdbc:mysql://fixture/auth
  case "$scenario" in
    flyway_enabled) flyway=true ;;
    invalid_mysql_url) mysql_url=jdbc:postgresql://fixture/auth; blocked=true ;;
    key32) current_key=$(printf 'x%.0s' {1..32}) ;;
    key256) current_key=$(printf 'x%.0s' {1..256}) ;;
    current_trailing_backslash) current_key="$(printf 'x%.0s' {1..32})\\" ;;
    previous_trailing_backslash) previous_key="$(printf 'x%.0s' {1..32})\\" ;;
    all_ascii) current_key=$(printf '%b' "$(printf '\\%03o' {33..126})"); previous_key="$current_key" ;;
    interpolation_token) current_key='synthetic-current-session-key-${USER}'; previous_key="$current_key" ;;
    missing_key) current_key=''; blocked=true ;;
    short_key) current_key=synthetic-short; blocked=true ;;
    long_key) current_key=$(printf 'x%.0s' {1..257}); blocked=true ;;
    whitespace_key) current_key='synthetic-current-session-key with-space'; blocked=true ;;
    nonascii_key) current_key='synthetic-current-session-key-é'; blocked=true ;;
    invalid_previous) previous_key=synthetic-short-previous; blocked=true ;;
    rotation) previous_key=synthetic-previous-session-key-000000000 ;;
    disabled) enabled=false; current_key='' ;;
    invalid_flag) enabled=invalid; blocked=true ;;
  esac
  result=0
  HOME="$case_dir/home" EC2_HOST=fixture EC2_USER=fixture SSH_KEY=fixture KNOWN_HOSTS=fixture \
    AUTH_LOGIN_JWT_ENABLED="$enabled" AUTH_SESSION_INTERNAL_KEY="$current_key" \
    AUTH_SESSION_PREVIOUS_INTERNAL_KEY="$previous_key" SPRING_FLYWAY_ENABLED="$flyway" MYSQL_URL="$mysql_url" \
    AUTH_LOGIN_JWT_PRIVATE_KEY_PEM=$'synthetic-private-key\nsecond-line' AUTH_LOGIN_JWT_PUBLIC_JWKS='{"keys":[]}' \
    bash "$fixture/run.sh" > "$case_dir/output" 2>&1 || result=$?

  if [[ "$blocked" == true ]]; then
    [[ "$result" -eq 1 && ! -e "$case_dir/local-work" && ! -e "$case_dir/remote-script" ]] || {
      echo "FAIL: $scenario did not stop before remote deployment"; exit 1;
    }
    if [[ -n "$current_key" ]] && grep -Fq "$current_key" "$case_dir/output"; then
      echo "FAIL: $scenario leaked current key"; exit 1;
    fi
    if [[ -n "$previous_key" ]] && grep -Fq "$previous_key" "$case_dir/output"; then
      echo "FAIL: $scenario leaked previous key"; exit 1;
    fi
    echo "PASS: $scenario"
    continue
  fi
  expected=0
  case "$scenario" in
    scp_failure) expected=23 ;;
    ssh_failure) expected=24 ;;
    cleanup_failure) expected=1 ;;
  esac
  [[ "$result" -eq "$expected" ]] || { echo "FAIL: $scenario exit=$result expected=$expected"; tail -n 8 "$case_dir/output"; exit 1; }
  if [[ -e "$case_dir/ssh-args" ]]; then
    # The remote body receives the migration check inputs; the password travels only in mysql.env.
    if [[ "$scenario" == flyway_enabled ]]; then expected_args="auth-service '' '' '' '' fixture"
    else expected_args="auth-service $(ls src/main/resources/db/migration | sed -nE 's/^V([0-9]+)__.*$/\1/p' | sort -n | tail -n 1) fixture 3306 auth fixture"; fi
    grep -Fq "$expected_args" "$case_dir/ssh-args" || { echo "FAIL: $scenario migration check arguments"; exit 1; }
    ! grep -Fq 'MYSQL_PWD' "$case_dir/ssh-args" || { echo "FAIL: $scenario leaked MySQL password"; exit 1; }
    [[ "$(cat "$case_dir/mysql.env")" == MYSQL_PWD=fixture ]] || { echo "FAIL: $scenario MySQL password file"; exit 1; }
  fi
  command docker compose --env-file "$case_dir/forwarded.env" -f deploy/service.yml config --environment \
    | CURRENT_EXPECTED="$current_key" PREVIOUS_EXPECTED="$previous_key" node -e '
      const fs = require("node:fs");
      const lines = fs.readFileSync(0, "utf8").split(/\r?\n/);
      for (const [name, expected] of [["AUTH_SESSION_INTERNAL_KEY", process.env.CURRENT_EXPECTED],
          ["AUTH_SESSION_PREVIOUS_INTERNAL_KEY", process.env.PREVIOUS_EXPECTED]]) {
        const line = lines.find(value => value.startsWith(name + "="));
        if ((line ? line.slice(name.length + 1) : "") !== expected) {
          throw new Error("Compose did not preserve " + name);
        }
      }'
  if [[ "$scenario" == success || "$scenario" == current_trailing_backslash ||
        "$scenario" == previous_trailing_backslash ]]; then
    command docker compose --env-file "$case_dir/forwarded.env" -f deploy/service.yml config --format json \
      | CURRENT_EXPECTED="$current_key" PREVIOUS_EXPECTED="$previous_key" node -e '
        const config = JSON.parse(require("node:fs").readFileSync(0, "utf8"));
        const values = config.services["auth-service"].environment;
        if (values.AUTH_SESSION_INTERNAL_KEY !== process.env.CURRENT_EXPECTED ||
            values.AUTH_SESSION_PREVIOUS_INTERNAL_KEY !== process.env.PREVIOUS_EXPECTED ||
            values.AUTH_LOGIN_JWT_PRIVATE_KEY_PEM !== "synthetic-private-key\nsecond-line" ||
            values.AUTH_LOGIN_JWT_PUBLIC_JWKS !== "{\"keys\":[]}") {
          throw new Error("Compose container environment did not preserve synthetic inputs");
        }'
  fi
  [[ -f "$case_dir/cleanup-attempted" ]] || { echo "FAIL: $scenario never attempted remote cleanup"; exit 1; }
  [[ ! -d "$(cat "$case_dir/local-work")" ]] || { echo "FAIL: $scenario left local secret files"; exit 1; }
  if [[ "$scenario" == cleanup_failure ]]; then
    grep -q '::warning::' "$case_dir/output"
    [[ -f "$case_dir/remote/actions.env" ]]
  else
    [[ ! -e "$case_dir/remote" ]] || { echo "FAIL: $scenario left remote secret files"; exit 1; }
  fi
  echo "PASS: $scenario"
done

# Execute the exact remote body with a mocked Docker command to prove config failure prevents replacement.
case_dir="$fixture/remote-validation"
mkdir -p "$case_dir"
export case_dir
awk '/<<.REMOTE./ { capture=1; next } capture && /^          REMOTE$/ { exit }
  capture { sub(/^          /, ""); print }' .github/workflows/deploy-prod.yml > "$fixture/remote.sh"
docker() {
  printf '%s\n' "$*" >> "$case_dir/docker-calls"
  if [[ "$*" == *'config --quiet' && "$scenario" == config_failure ]]; then return 26; fi
  if [[ "$1" == run ]]; then
    case "$scenario" in
      migration_missing) echo 0 ;;
      history_failure) return 1 ;;
      *) echo 1 ;;
    esac
  fi
}
export -f docker
for scenario in valid_config config_failure migration_applied migration_missing history_failure; do
  export scenario
  : > "$case_dir/docker-calls"
  # The workflow always passes eight arguments; an empty version means Flyway runs inside the container.
  args=("$case_dir/temporary" auth-service '' '' '' '' fixture fixture-net)
  if [[ "$scenario" == migration_* || "$scenario" == history_failure ]]; then
    args=("$case_dir/temporary" auth-service 4 fixture-db 3306 auth fixture fixture-net)
  fi
  result=0
  bash "$fixture/remote.sh" "${args[@]}" > "$case_dir/output" 2>&1 || result=$?
  calls=$(wc -l < "$case_dir/docker-calls")
  case "$scenario" in
    config_failure) [[ "$result" -eq 26 && "$calls" -eq 1 ]] ;;
    valid_config) [[ "$result" -eq 0 && "$calls" -eq 2 ]] ;;
    migration_applied) [[ "$result" -eq 0 && "$calls" -eq 3 ]] && tail -n 1 "$case_dir/docker-calls" | grep -q ' up ' ;;
    *) [[ "$result" -eq 1 && "$calls" -eq 2 ]] && ! grep -q ' up ' "$case_dir/docker-calls" ;;
  esac || { echo "FAIL: remote_$scenario exit=$result calls=$calls"; exit 1; }
  head -n 1 "$case_dir/docker-calls" | grep -q 'config --quiet$'
  if [[ "$calls" -ge 2 && "$scenario" != valid_config ]]; then
    sed -n 2p "$case_dir/docker-calls" | grep -Fq "run --rm --network fixture-net --env-file $case_dir/temporary/mysql.env mysql:8.4.13 mysql -h fixture-db -P 3306 -u fixture"
  fi
  echo "PASS: remote_$scenario"
done
