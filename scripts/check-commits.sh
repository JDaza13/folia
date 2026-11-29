#!/usr/bin/env bash
# Checks commit messages and PR titles against the rules in docs/COMMITS.md.
#
#   scripts/check-commits.sh [<revision-range>]   every non-merge commit in the range
#                                                 (default: origin/main..HEAD)
#   scripts/check-commits.sh --header "<text>"    a single first line, e.g. a PR title
#
# The allowed types and scopes are read from the tables in docs/COMMITS.md, so adding a
# row there is all it takes to allow a new one. Only the form is checked: wording, mood and
# the choice of type are for review.
set -euo pipefail

doc="$(git rev-parse --show-toplevel)/docs/COMMITS.md"
max_header=72

# The backticked first column of the table under "## <heading>", joined with "|".
table_keys() {
  awk -v heading="## $1" '
    { sub(/\r$/, "") }
    $0 == heading { inside = 1; next }
    inside && /^## / { exit }
    inside && /^\| `[a-z0-9-]+`/ { split($0, cell, "`"); print cell[2] }
  ' "$doc" | paste -sd '|' -
}

types=$(table_keys Types)
scopes=$(table_keys Scopes)
if [[ -z $types || -z $scopes ]]; then
  echo "Could not read the Types and Scopes tables from $doc" >&2
  exit 2
fi
header_re="^($types)(\(($scopes)\))?!?: [^ ].*$"

errors=0

fail() { # <where> <problem>
  errors=$((errors + 1))
  if [[ -n ${GITHUB_ACTIONS:-} ]]; then
    local message=${2//'%'/'%25'}
    echo "::error title=$1::$message"
  else
    echo "$1: $2"
  fi
}

check_header() { # <where> <first line>
  local where=$1 header=$2
  if [[ $header =~ ^(fixup|squash|amend)! ]]; then
    fail "$where" "\"$header\": squash it into its commit before merging (rebase-merge keeps every commit as it is)"
    return
  fi
  if [[ ! $header =~ $header_re ]]; then
    fail "$where" "\"$header\" doesn't match <type>[(<scope>)][!]: <description> with a type and scope from docs/COMMITS.md"
  fi
  if ((${#header} > max_header)); then
    fail "$where" "the first line is ${#header} characters; the limit is $max_header"
  fi
  if [[ $header == *. ]]; then
    fail "$where" "the first line ends with a full stop"
  fi
  if [[ $header =~ [[:space:]]$ ]]; then
    fail "$where" "the first line ends with a space"
  fi
}

check_message() { # <where> <full message>
  local where=$1 message=${2//$'\r'/}
  local header second wrong_breaking
  header=$(sed -n 1p <<<"$message")
  second=$(sed -n 2p <<<"$message")
  check_header "$where" "$header"
  if [[ -n $second ]]; then
    fail "$where" "leave the second line blank, between the first line and the body"
  fi
  wrong_breaking=$(grep -iE '^breaking[ -]change:' <<<"$message" | grep -vE '^BREAKING[ -]CHANGE: ' || true)
  if [[ -n $wrong_breaking ]]; then
    fail "$where" "write the breaking-change footer as \"BREAKING CHANGE: <what and why>\", in capitals"
  fi
}

if [[ ${1:-} == --header ]]; then
  if (($# != 2)); then
    echo "usage: $0 --header \"<text>\"" >&2
    exit 2
  fi
  check_header "PR title" "$2"
  checked="the PR title"
else
  range=${1:-origin/main..HEAD}
  # Listed up front, not in a process substitution: a range that doesn't resolve (a shallow
  # fetch, a renamed base branch) must fail the check, not pass with nothing checked.
  if ! commits=$(git rev-list --no-merges --reverse "$range"); then
    echo "Could not list the commits in $range; nothing was checked." >&2
    exit 2
  fi
  count=0
  while read -r sha; do
    [[ -n $sha ]] || continue
    count=$((count + 1))
    check_message "commit ${sha:0:7}" "$(git log -1 --format=%B "$sha")"
  done <<<"$commits"
  checked="$count commit(s) in $range"
fi

if ((errors)); then
  echo "$errors problem(s) in $checked. The rules are in docs/COMMITS.md." >&2
  exit 1
fi
echo "OK: $checked."
