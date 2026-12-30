#!/bin/bash
# toolchain.sh DIR: makes the directory for gradle's -PtoolchainDir=DIR. See cc.
here=$(cd "$(dirname "$(readlink -f "$0")")" && pwd)
mkdir -p "$1" && cd "$1" || exit 1
for name in gcc g++; do ln -sf "$here/cc" $name; done
# ftlc writes no symbols that would have to go.
printf '#!/bin/sh\nexit 0\n' > strip
printf '#!/bin/sh\nexec pkg-config "$@"\n' > pkg-config
sed -i 's#exec pkg-config#exec /usr/bin/pkg-config#' pkg-config
chmod +x strip pkg-config
