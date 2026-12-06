#!/usr/bin/env sh
# Builds the CLI from source and links it onto your PATH (~/.local/bin by default).
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PREFIX="${PREFIX:-$HOME/.local}"
command -v java >/dev/null || { echo "Java 21+ is required" >&2; exit 1; }
command -v mvn >/dev/null || { echo "Maven 3.9+ is required" >&2; exit 1; }
(cd "$ROOT" && mvn -q -B -pl developer-cli -am -DskipTests package)
mkdir -p "$PREFIX/bin" "$PREFIX/share/codeatlas"
cp "$ROOT/developer-cli/target/codeatlas-cli.jar" "$PREFIX/share/codeatlas/codeatlas-cli.jar"
cat > "$PREFIX/bin/codeatlas" <<LAUNCH
#!/usr/bin/env sh
exec java -jar "$PREFIX/share/codeatlas/codeatlas-cli.jar" "\$@"
LAUNCH
chmod +x "$PREFIX/bin/codeatlas"
echo "Installed: $PREFIX/bin/codeatlas  (make sure $PREFIX/bin is on your PATH)"
