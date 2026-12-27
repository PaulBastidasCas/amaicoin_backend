package ec.amaicoin.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import ec.amaicoin.db.channel.DbChannel;
import ec.amaicoin.support.DatabaseTest;
import jakarta.persistence.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import jakarta.persistence.metamodel.EntityType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Cada entidad, vista y enumerado coincide con la base: mismas columnas, tipos compatibles y ninguna escritura que los
 * permisos reales no admitan. Una entidad nueva queda comprobada sin tocar esta clase.
 */
class EntityMappingTest extends DatabaseTest {

    /** Los tipos de PostgreSQL que usa el esquema y con qué se leen en Java. Los enumerados van aparte. */
    private static final Map<String, Set<Class<?>>> TIPOS = Map.ofEntries(
            Map.entry("uuid", Set.of(UUID.class)),
            Map.entry("varchar", Set.of(String.class)),
            Map.entry("text", Set.of(String.class)),
            Map.entry("jsonb", Set.of(String.class)),
            Map.entry("inet", Set.of(String.class)),
            Map.entry("bool", Set.of(boolean.class, Boolean.class)),
            Map.entry("int2", Set.of(short.class, Short.class, int.class, Integer.class)),
            Map.entry("int4", Set.of(int.class, Integer.class)),
            Map.entry("int8", Set.of(long.class, Long.class)),
            Map.entry("numeric", Set.of(BigDecimal.class)),
            Map.entry("date", Set.of(LocalDate.class)),
            Map.entry("time", Set.of(LocalTime.class)),
            Map.entry("timestamp", Set.of(LocalDateTime.class)),
            Map.entry("timestamptz", Set.of(OffsetDateTime.class)));

    private static final Map<String, String> NOMBRES_PROPIOS =
            Map.of("game_level_enum", "GameDifficulty", "pass_mission_enum", "PassMissionKind");

    private static final String COLUMNAS = """
            SELECT a.attname AS nombre, t.typname AS tipo, t.typtype = 'e' AS es_enumerado, a.attnotnull AS obligatoria,
                   c.relkind = 'r' AND has_column_privilege('amaicoin_admin', c.oid, a.attnum, 'INSERT') AS se_inserta,
                   c.relkind = 'r' AND has_column_privilege('amaicoin_admin', c.oid, a.attnum, 'UPDATE') AS se_cambia
              FROM pg_class c
              JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum > 0 AND NOT a.attisdropped
              JOIN pg_type t ON t.oid = a.atttypid
             WHERE c.relnamespace = 'public'::regnamespace AND c.relname = ?""";

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transacciones;

    TransactionTemplate transaccion;

    @BeforeEach
    void ingresarComoAdministrador() throws SQLException {
        String admin = consultaComoPropietario("SELECT id FROM users WHERE role = 'ADMIN'");
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(admin, null, "ROLE_ADMIN"));
        transaccion = new TransactionTemplate(transacciones);
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    /** Nadie lee user_credentials ni auth_tokens fuera de las funciones de la base, y flyway_schema_history es de Flyway. */
    @Test
    void cadaTablaYCadaVistaTieneSuEntidad() {
        List<String> enLaBase = jdbc.queryForList("""
                SELECT relname FROM pg_class
                 WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r', 'v')
                   AND relname NOT IN ('user_credentials', 'auth_tokens', 'flyway_schema_history')""", String.class);
        assertThat(em.getMetamodel().getEntities().stream().map(entidad -> tabla(entidad.getJavaType())))
                .containsExactlyInAnyOrderElementsOf(enLaBase);
    }

    @TestFactory
    List<DynamicTest> cadaEntidadTieneLasColumnasDeSuTabla() {
        return porEntidad(entidad -> {
            Map<String, Columna> enLaBase = columnas(entidad);
            assertThat(enLaBase).as("%s no existe en la base", tabla(entidad)).isNotEmpty();
            assertThat(campos(entidad).keySet()).containsExactlyInAnyOrderElementsOf(enLaBase.keySet());
        });
    }

    @TestFactory
    List<DynamicTest> cadaCampoTieneUnTipoCompatible() {
        return porEntidad(entidad -> {
            Map<String, Columna> enLaBase = columnas(entidad);
            campos(entidad).forEach((nombre, campo) -> {
                Columna columna = enLaBase.get(nombre);
                if (columna.esEnumerado()) {
                    assertThat(campo.getType()).as(nombre).isEqualTo(claseDelEnumerado(columna.tipo()));
                } else {
                    assertThat(TIPOS).as("Falta el tipo %s", columna.tipo()).containsKey(columna.tipo());
                    assertThat(TIPOS.get(columna.tipo())).as(nombre).contains(campo.getType());
                }
                if (campo.getType().isPrimitive()) {
                    assertThat(columna.obligatoria()).as("%s puede venir vacía: usa la clase, no el primitivo", nombre).isTrue();
                }
            });
        });
    }

    @TestFactory
    List<DynamicTest> ningunaEntidadEscribeLoQueLaBaseNoPermite() {
        return porEntidad(entidad -> {
            if (entidad.isAnnotationPresent(Immutable.class)) {
                return;
            }
            Map<String, Columna> enLaBase = columnas(entidad);
            campos(entidad).forEach((nombre, campo) -> {
                Column columna = campo.getAnnotation(Column.class);
                Columna real = enLaBase.get(nombre);
                if (campo.isAnnotationPresent(Id.class)) {
                    return;                                  // identifica la fila: nunca cambia
                }
                boolean esVersion = campo.isAnnotationPresent(Version.class);      // la maneja Hibernate
                assertThat(esVersion || !columna.insertable() || real.seInserta()).as("%s no se puede insertar", nombre).isTrue();
                assertThat(!columna.updatable() || real.seCambia()).as("%s no se puede cambiar", nombre).isTrue();
            });
        });
    }

    @TestFactory
    List<DynamicTest> cadaEntidadSePuedeConsultar() {
        return porEntidad(entidad -> DbChannel.ADMIN.call(() -> transaccion.execute(estado ->
                em.createQuery("select e from " + entidad.getSimpleName() + " e", entidad).setMaxResults(5).getResultList())));
    }

    @Test
    void cadaEnumeradoTieneLosValoresDeLaBaseYEnSuOrden() {
        Map<String, String> enLaBase = new HashMap<>();
        jdbc.query("""
                SELECT t.typname, string_agg(e.enumlabel, ',' ORDER BY e.enumsortorder)
                  FROM pg_type t JOIN pg_enum e ON e.enumtypid = t.oid GROUP BY t.typname""",
                fila -> { enLaBase.put(fila.getString(1), fila.getString(2)); });
        assertThat(enLaBase).hasSizeGreaterThanOrEqualTo(22);
        enLaBase.forEach((tipo, valores) -> assertThat(Arrays.stream(claseDelEnumerado(tipo).getEnumConstants())
                .map(valor -> ((Enum<?>) valor).name())).as(tipo).containsExactly(valores.split(",")));
    }

    private record Columna(String tipo, boolean esEnumerado, boolean obligatoria, boolean seInserta, boolean seCambia) {
    }

    private interface Comprobacion {
        void sobre(Class<?> entidad);
    }

    private List<DynamicTest> porEntidad(Comprobacion comprobacion) {
        return em.getMetamodel().getEntities().stream().map(EntityType::getJavaType)
                .map(clase -> DynamicTest.dynamicTest(clase.getSimpleName(), () -> comprobacion.sobre(clase))).toList();
    }

    private Map<String, Columna> columnas(Class<?> entidad) {
        Map<String, Columna> columnas = new HashMap<>();
        jdbc.query(COLUMNAS, fila -> {
            columnas.put(fila.getString("nombre"), new Columna(fila.getString("tipo"), fila.getBoolean("es_enumerado"),
                    fila.getBoolean("obligatoria"), fila.getBoolean("se_inserta"), fila.getBoolean("se_cambia")));
        }, tabla(entidad));
        return columnas;
    }

    private static Map<String, Field> campos(Class<?> entidad) {
        Map<String, Field> campos = new HashMap<>();
        for (Field campo : entidad.getDeclaredFields()) {
            if (campo.isAnnotationPresent(Column.class) && !Modifier.isStatic(campo.getModifiers())) {
                campos.put(campo.getAnnotation(Column.class).name(), campo);
            }
        }
        return campos;
    }

    private static String tabla(Class<?> entidad) {
        return entidad.getAnnotation(Table.class).name();
    }

    /** {@code order_status_enum} es OrderStatus. */
    private static Class<?> claseDelEnumerado(String tipo) {
        StringBuilder nombre = new StringBuilder();
        for (String parte : tipo.replaceFirst("_enum$", "").split("_")) {
            nombre.append(Character.toUpperCase(parte.charAt(0))).append(parte.substring(1));
        }
        try {
            return Class.forName("ec.amaicoin.domain.enums." + NOMBRES_PROPIOS.getOrDefault(tipo, nombre.toString()));
        } catch (ClassNotFoundException ex) {
            throw new AssertionError("Falta el enumerado de Java para " + tipo, ex);
        }
    }
}
