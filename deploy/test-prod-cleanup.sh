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
    fi
  done
  if [[ "$scenario" == scp_failure ]]; then return 23; fi
}
install() {
  # This test covers cleanup; host permission changes are mocked.
  mkdir -p "${@: -1}"
}
export -f ssh scp install

for scenario in success scp_failure ssh_failure cleanup_failure missing_key short_key long_key whitespace_key \
  nonascii_key invalid_previous rotation disabled invalid_flag key32 key256; do
  case_dir="$fixture/$scenario"
  mkdir -p "$case_dir/home"
  export scenario case_dir
  current_key=synthetic-current-session-key-0000000000
  previous_key=''
  enabled=''
  blocked=false
  case "$scenario" in
    key32) current_key=$(printf 'x%.0s' {1..32}) ;;
    key256) current_key=$(printf 'x%.0s' {1..256}) ;;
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
    AUTH_SESSION_PREVIOUS_INTERNAL_KEY="$previous_key" \
    AUTH_LOGIN_JWT_PRIVATE_KEY_PEM=synthetic-private-key AUTH_LOGIN_JWT_PUBLIC_JWKS='{"keys":[]}' \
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
  if [[ -n "$current_key" ]]; then
    grep -Fq "AUTH_SESSION_INTERNAL_KEY='$current_key'" "$case_dir/forwarded.env"
  fi
  if [[ -n "$previous_key" ]]; then
    grep -Fq "AUTH_SESSION_PREVIOUS_INTERNAL_KEY='$previous_key'" "$case_dir/forwarded.env"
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
}
export -f docker
for scenario in valid_config config_failure; do
  export scenario
  : > "$case_dir/docker-calls"
  result=0
  bash "$fixture/remote.sh" "$case_dir/temporary" auth-service > "$case_dir/output" 2>&1 || result=$?
  if [[ "$scenario" == config_failure ]]; then
    [[ "$result" -eq 26 && $(wc -l < "$case_dir/docker-calls") -eq 1 ]]
  else
    [[ "$result" -eq 0 && $(wc -l < "$case_dir/docker-calls") -eq 2 ]]
  fi
  head -n 1 "$case_dir/docker-calls" | grep -q 'config --quiet$'
  echo "PASS: remote_$scenario"
done
