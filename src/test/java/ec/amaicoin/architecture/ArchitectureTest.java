package ec.amaicoin.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import ec.amaicoin.db.api.DbCall;
import ec.amaicoin.db.error.DbRetry;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** SAD 8.4: las reglas que mantienen separados los módulos y las capas. */
class ArchitectureTest {

    private static final List<String> MODULOS = List.of("security", "commerce", "gamification", "avatar", "economy");

    private static final JavaClasses CLASES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("ec.amaicoin");

    @Test
    void lasCapasSeUsanEnUnSoloSentido() {
        noClasses().that().resideInAnyPackage(capa("infrastructure"))
                .should().dependOnClassesThat().resideInAnyPackage(capas("application", "api")).check(CLASES);
        noClasses().that().resideInAnyPackage(capa("application"))
                .should().dependOnClassesThat().resideInAnyPackage(capa("api")).check(CLASES);
    }

    /** Ni sus clases, ni sus repositorios, ni sus entidades ni sus funciones de la base: lo que cruza módulos lo hace la base. */
    @Test
    void unModuloNoUsaOtro() {
        for (String modulo : MODULOS) {
            String[] ajenos = MODULOS.stream().filter(otro -> !otro.equals(modulo))
                    .flatMap(otro -> List.of("ec.amaicoin." + otro + "..", "ec.amaicoin.domain.repository." + otro + "..",
                            "ec.amaicoin.domain.entity." + otro + "..", "ec.amaicoin.db.api." + otro + "..").stream())
                    .toArray(String[]::new);
            noClasses().that().resideInAnyPackage("ec.amaicoin." + modulo + "..", "ec.amaicoin.db.api." + modulo + "..")
                    .should().dependOnClassesThat().resideInAnyPackage(ajenos).check(CLASES);
        }
    }

    /** Lo común no depende de un módulo, y nadie más arma una llamada: así cada función se escribe una sola vez. */
    @Test
    void lasFuncionesDeLaBaseSeLlamanDesdeLaClaseDeSuModulo() {
        noClasses().that().resideInAPackage("ec.amaicoin.db.api").should().dependOnClassesThat()
                .resideInAnyPackage(MODULOS.stream().map(modulo -> "ec.amaicoin.db.api." + modulo + "..").toArray(String[]::new))
                .check(CLASES);
        noClasses().that().resideOutsideOfPackage("ec.amaicoin.db.api..")
                .should().dependOnClassesThat().belongToAnyOf(DbCall.class).check(CLASES);
        for (String modulo : MODULOS) {
            assertThat(CLASES.stream().filter(clase -> clase.getPackageName().equals("ec.amaicoin.db.api." + modulo))
                    .filter(clase -> clase.getSimpleName().endsWith("Db"))).as(modulo).hasSize(1);
        }
    }

    @Test
    void unaEntidadNoLlegaALaApi() {
        noClasses().that().resideInAnyPackage(capa("api")).should().dependOnClassesThat()
                .resideInAnyPackage("ec.amaicoin.domain.entity..", "ec.amaicoin.domain.repository..").check(CLASES);
    }

    @Test
    void losServiciosNoEscribenSql() {
        noClasses().that().resideInAnyPackage(capas("application", "api"))
                .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "java.sql..").check(CLASES);
    }

    /** RNF-REN-04: un choque entre dos personas se repite solo, no se le devuelve a una de ellas. */
    @Test
    void todaTransaccionDeUnServicioSeRepiteSiChoca() {
        List<String> sinRepetir = CLASES.stream().filter(clase -> clase.isAnnotatedWith(Service.class))
                .flatMap(clase -> clase.getMethods().stream()
                        .filter(metodo -> abreTransaccion(clase, metodo))
                        .filter(metodo -> !clase.isAnnotatedWith(DbRetry.class) && !metodo.isAnnotatedWith(DbRetry.class)))
                .map(JavaMethod::getFullName).toList();
        assertThat(sinRepetir).isEmpty();
    }

    /** En la descripción de la API cada dato se conoce por su nombre: si dos se llaman igual, uno tapa al otro. */
    @Test
    void dosDatosNoSeLlamanIgual() {
        Map<String, List<String>> porNombre = CLASES.stream()
                .filter(clase -> (clase.isRecord() || clase.isEnum()) && clase.getModifiers().contains(JavaModifier.PUBLIC))
                .collect(Collectors.groupingBy(JavaClass::getSimpleName, TreeMap::new,
                        Collectors.mapping(JavaClass::getName, Collectors.toList())));
        porNombre.values().removeIf(clases -> clases.size() == 1);
        assertThat(porNombre).isEmpty();
    }

    /** Una con MANDATORY es parte de otra, y con NOT_SUPPORTED no hay ninguna. */
    private static boolean abreTransaccion(JavaClass clase, JavaMethod metodo) {
        if (!metodo.getModifiers().contains(JavaModifier.PUBLIC) || metodo.getModifiers().contains(JavaModifier.STATIC)) {
            return false;
        }
        return metodo.tryGetAnnotationOfType(Transactional.class).or(() -> clase.tryGetAnnotationOfType(Transactional.class))
                .filter(transaccion -> transaccion.propagation() == Propagation.REQUIRED).isPresent();
    }

    /** El paquete de esa capa en cada módulo. */
    private static String[] capa(String nombre) {
        return MODULOS.stream().map(modulo -> "ec.amaicoin." + modulo + ".*." + nombre + "..").toArray(String[]::new);
    }

    private static String[] capas(String... nombres) {
        return Arrays.stream(nombres).flatMap(nombre -> Arrays.stream(capa(nombre))).toArray(String[]::new);
    }
}
