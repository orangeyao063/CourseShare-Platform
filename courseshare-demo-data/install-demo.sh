#!/usr/bin/env bash
set -euo pipefail

bundle=$(cd -- "$(dirname -- "$0")" && pwd)
upload_dir=$(readlink -f -- "${1:-/var/lib/courseshare/uploads}")
[[ $EUID -eq 0 && -d "$upload_dir" ]] || {
  echo "Run as root and provide the existing CourseShare upload directory." >&2
  exit 1
}

mysql --protocol=SOCKET -u root --batch --skip-column-names courseshare \
  -e 'SELECT 1 FROM courses LIMIT 0; SELECT index_status FROM materials LIMIT 0;' >/dev/null

month_dir=$upload_dir/202611
if [[ ! -d "$month_dir" ]]; then
  install -d -m 0755 "$month_dir"
  chown --reference="$upload_dir" "$month_dir"
fi

for file in "$bundle"/uploads/202611/*.md; do
  destination=$month_dir/${file##*/}
  if [[ -e "$destination" ]]; then
    cmp -s -- "$file" "$destination" || {
      echo "Conflicting file: $destination" >&2
      exit 1
    }
  else
    install -m 0644 "$file" "$destination"
  fi
done

mysql --protocol=SOCKET -u root --default-character-set=utf8mb4 courseshare \
  < "$bundle/demo-courses.sql"
