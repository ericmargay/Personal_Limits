#!/bin/sh
# Crea Config/Local.xcconfig con tu equipo de firma y tu prefijo de
# identificadores, para compilar Personal Limits en tu iPhone.
#
#   scripts/configure.sh                     # pregunta (y propone tu Team ID)
#   scripts/configure.sh ABCDE12345 com.tu   # sin preguntas
#   scripts/configure.sh --force …           # rehace un Local.xcconfig existente
set -eu

cd "$(dirname "$0")/.."
OUT="${PL_LOCAL_XCCONFIG:-Config/Local.xcconfig}"

FORCE=0
if [ "${1:-}" = "--force" ]; then FORCE=1; shift; fi
if [ -f "$OUT" ] && [ "$FORCE" -eq 0 ]; then
  echo "Ya existe $OUT:"
  sed 's/^/  /' "$OUT"
  echo "Usa --force para rehacerlo."
  exit 0
fi

TEAM="${1:-}"
PREFIX="${2:-}"

# Team IDs de los certificados "Apple Development" del llavero: es el campo OU.
detect_teams() {
  tmp=$(mktemp -d)
  security find-certificate -a -c "Apple Development" -p 2>/dev/null |
    awk -v dir="$tmp" '/BEGIN CERT/{n++} {print > (dir "/" n ".pem")}'
  for pem in "$tmp"/*.pem; do
    [ -f "$pem" ] || continue
    subject=$(openssl x509 -in "$pem" -noout -subject 2>/dev/null || true)
    ou=$(printf '%s' "$subject" | sed -n 's/.*OU *= *\([A-Z0-9]\{10\}\).*/\1/p')
    org=$(printf '%s' "$subject" | sed -n 's/.*O *= *\([^,/]*\).*/\1/p')
    [ -n "$ou" ] && printf '%s  %s\n' "$ou" "$org"
  done | sort -u
  rm -rf "$tmp"
}

if [ -z "$TEAM" ]; then
  teams=$(detect_teams)
  if [ -n "$teams" ]; then
    echo "Equipos encontrados en tus certificados de desarrollo:"
    printf '%s\n' "$teams" | sed 's/^/  /'
    suggestion=$(printf '%s\n' "$teams" | head -n 1 | cut -d' ' -f1)
  else
    echo "No encontré certificados \"Apple Development\". Abre Xcode › Settings › Accounts,"
    echo "añade tu Apple ID (vale uno gratuito) y pulsa Manage Certificates › + › Apple Development."
    suggestion=""
  fi
  printf 'Team ID [%s]: ' "$suggestion"
  read -r TEAM
  TEAM="${TEAM:-$suggestion}"
fi

if ! printf '%s' "$TEAM" | grep -Eq '^[A-Z0-9]{10}$'; then
  echo "El Team ID debe tener 10 letras mayúsculas o números (p. ej. ABCDE12345)." >&2
  exit 1
fi

if [ -z "$PREFIX" ]; then
  default_prefix="com.$(printf '%s' "$TEAM" | tr '[:upper:]' '[:lower:]')"
  printf 'Prefijo de identificadores, único y tuyo [%s]: ' "$default_prefix"
  read -r PREFIX
  PREFIX="${PREFIX:-$default_prefix}"
fi

if ! printf '%s' "$PREFIX" | grep -Eq '^[A-Za-z][A-Za-z0-9-]*(\.[A-Za-z0-9-]+)+$'; then
  echo "El prefijo debe parecerse a com.tunombre (letras, números, guiones y puntos)." >&2
  exit 1
fi

cat > "$OUT" <<CONF
// Generado por scripts/configure.sh. No se sube al repositorio.
DEVELOPMENT_TEAM = $TEAM
PL_BUNDLE_ID_PREFIX = $PREFIX
CONF

echo "Listo: $OUT"
echo "  App:       $PREFIX.personallimits"
echo "  App Group: group.$PREFIX.personallimits"
echo "Abre PersonalLimits.xcodeproj, elige el esquema PersonalLimits y tu iPhone, y pulsa Run."
