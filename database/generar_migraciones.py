#!/usr/bin/env python3
"""Regenera V1 y R de db/migration desde schema_v16.sql, que es la fuente.

Uso:  python generar_migraciones.py             escribe V1 y R
      python generar_migraciones.py --revisar   no escribe: falla si alguna quedó desactualizada

R lleva la huella de todas las migraciones V. Al agregar una V3, V4…, la huella cambia y Flyway vuelve a
aplicar R en ese mismo despliegue: sin eso, una tabla nueva quedaría sin RLS y una función reemplazada, sin
su search_path fijo. Una vez instalada la base no se cambian las secciones 1 a 18 ni la 20: los cambios van en
una migración V nueva, y después se ejecuta este programa.
"""
import hashlib, pathlib, sys
D = pathlib.Path(__file__).resolve().parent; RAYA = "-- " + "=" * 76 + "\n"
M = next((p for p in (D / "db/migration", D.parent / "src/main/resources/db/migration") if p.is_dir()), D / "db/migration")   # suelto o dentro del backend
s = (D / "schema_v16.sql").read_text(encoding="utf-8")
a, b = s.index(RAYA + "-- 19. SEGURIDAD"), s.index(RAYA + "-- 20. DICCIONARIO")
cab = lambda t, extra="": f"{RAYA}--  AMAICOIN V16 · {t}\n--  Archivo generado desde schema_v16.sql, que es la fuente: no lo edites aquí.\n{extra}{RAYA}\n"
V1, R = "V1__amaicoin_esquema.sql", "R__amaicoin_seguridad.sql"
nuevo = {V1: cab("V1: ESQUEMA (secciones 1 a 18 y 20)") + s[:a] + s[b:]}
texto = {p.name: p.read_text(encoding="utf-8") for p in M.glob("V*.sql")} | nuevo
huella = hashlib.sha256("".join(f"{n}\n{texto[n]}\n" for n in sorted(texto)).encode()).hexdigest()
nuevo[R] = cab("R: SEGURIDAD (sección 19, repetible)", f"--  Huella de las migraciones V: {huella}\n") + s[a:b].rstrip("\n") + "\n"
viejos = [n for n, t in nuevo.items() if not (M / n).exists() or (M / n).read_text(encoding="utf-8") != t]
if "--revisar" in sys.argv:
    sys.exit(f"Desactualizadas: {', '.join(viejos)}. Ejecuta generar_migraciones.py" if viejos else 0)
for n, t in nuevo.items(): (M / n).write_text(t, encoding="utf-8", newline="\n")
print("Migraciones al día:", ", ".join(sorted(texto)), "y", R)
