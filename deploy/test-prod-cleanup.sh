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
    cat > /dev/null
    if [[ "$scenario" == ssh_failure ]]; then return 24; fi
  fi
}

scp() {
  local argument
  for argument in "$@"; do
    if [[ "$argument" == */actions.env ]]; then
      cp "$argument" "$case_dir/remote/actions.env"
      dirname "$argument" > "$case_dir/local-work"
    fi
  done
  if [[ "$scenario" == scp_failure ]]; then return 23; fi
}
install() {
  # This test covers cleanup; host permission changes are mocked.
  mkdir -p "${@: -1}"
}
export -f ssh scp install

for scenario in success scp_failure ssh_failure cleanup_failure; do
  case_dir="$fixture/$scenario"
  mkdir -p "$case_dir/home"
  export scenario case_dir
  result=0
  HOME="$case_dir/home" EC2_HOST=fixture EC2_USER=fixture SSH_KEY=fixture KNOWN_HOSTS=fixture \
    AUTH_LOGIN_JWT_PRIVATE_KEY_PEM=synthetic-private-key AUTH_LOGIN_JWT_PUBLIC_JWKS='{"keys":[]}' \
    bash "$fixture/run.sh" > "$case_dir/output" 2>&1 || result=$?

  expected=0
  case "$scenario" in
    scp_failure) expected=23 ;;
    ssh_failure) expected=24 ;;
    cleanup_failure) expected=1 ;;
  esac
  [[ "$result" -eq "$expected" ]] || { echo "FAIL: $scenario exit=$result expected=$expected"; tail -n 8 "$case_dir/output"; exit 1; }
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
