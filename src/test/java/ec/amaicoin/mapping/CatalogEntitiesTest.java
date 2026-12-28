package ec.amaicoin.mapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.db.error.DbErrorCode;
import ec.amaicoin.domain.entity.avatar.AvatarVote;
import ec.amaicoin.domain.entity.avatar.UserAvatarEquipped;
import ec.amaicoin.domain.entity.commerce.Cart;
import ec.amaicoin.domain.entity.commerce.CartInventory;
import ec.amaicoin.domain.entity.commerce.Location;
import ec.amaicoin.domain.entity.commerce.Product;
import ec.amaicoin.domain.entity.commerce.Schedule;
import ec.amaicoin.domain.entity.commerce.ServiceException;
import ec.amaicoin.domain.entity.economy.AppSetting;
import ec.amaicoin.domain.entity.gamification.Game;
import ec.amaicoin.domain.entity.gamification.GameLevel;
import ec.amaicoin.domain.enums.AvatarRarity;
import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.domain.enums.ProductType;
import ec.amaicoin.domain.repository.avatar.AvatarVoteRepository;
import ec.amaicoin.domain.repository.avatar.UserAvatarEquippedRepository;
import ec.amaicoin.domain.repository.commerce.AdminRealRevenueRepository;
import ec.amaicoin.domain.repository.commerce.CartInventoryRepository;
import ec.amaicoin.domain.repository.commerce.CartRepository;
import ec.amaicoin.domain.repository.commerce.InventoryStatusRepository;
import ec.amaicoin.domain.repository.commerce.LocationRepository;
import ec.amaicoin.domain.repository.commerce.ProductRepository;
import ec.amaicoin.domain.repository.commerce.ScheduleRepository;
import ec.amaicoin.domain.repository.commerce.ServiceExceptionRepository;
import ec.amaicoin.domain.repository.economy.AdminCoinLiabilityRepository;
import ec.amaicoin.domain.repository.economy.AppSettingRepository;
import ec.amaicoin.domain.repository.economy.LedgerMismatchesRepository;
import ec.amaicoin.domain.repository.gamification.GameLeaderboardRepository;
import ec.amaicoin.domain.repository.gamification.GameLevelRepository;
import ec.amaicoin.domain.repository.gamification.GameRepository;
import ec.amaicoin.domain.repository.gamification.RewardHistoryRepository;
import ec.amaicoin.domain.view.commerce.InventoryStatusRow;
import ec.amaicoin.support.EntityTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

/** Lo que Java sí escribe del catálogo y del avatar, y las vistas que se leen como registros. */
class CatalogEntitiesTest extends EntityTest {

    @Autowired
    ProductRepository productos;

    @Autowired
    LocationRepository escuelas;

    @Autowired
    CartRepository carritos;

    @Autowired
    ScheduleRepository franjas;

    @Autowired
    ServiceExceptionRepository diasSinAtencion;

    @Autowired
    CartInventoryRepository inventario;

    @Autowired
    InventoryStatusRepository existencias;

    @Autowired
    AdminRealRevenueRepository ingresos;

    @Autowired
    GameRepository juegos;

    @Autowired
    GameLevelRepository niveles;

    @Autowired
    GameLeaderboardRepository rankingDeJuegos;

    @Autowired
    RewardHistoryRepository premios;

    @Autowired
    UserAvatarEquippedRepository prendasPuestas;

    @Autowired
    AvatarVoteRepository votos;

    @Autowired
    AppSettingRepository parametros;

    @Autowired
    LedgerMismatchesRepository descuadres;

    @Autowired
    AdminCoinLiabilityRepository deuda;

    @BeforeEach
    void ingresarComoAdministrador() throws Exception {
        actuarComoAdministrador();
    }

    @Test
    void guardarDevuelveLaFilaComoQuedoEnLaBase() {
        Product cafe = admin(() -> productos.save(new Product("Café", new BigDecimal("1.25"), ProductType.PHYSICAL)));
        assertThat(cafe.getCreatedAt()).isNotNull();
        assertThat(cafe.getVersion()).isZero();

        Product masCaro = admin(() -> {
            Product leido = productos.findById(cafe.getId()).orElseThrow();
            leido.setPrice(new BigDecimal("1.50"));
            return productos.save(leido);
        });
        assertThat(masCaro.getVersion()).isEqualTo(1);
        assertThat(masCaro.getUpdatedAt()).isAfter(cafe.getUpdatedAt());

        Product prenda = admin(() -> productos.save(prendaGratis("HAT")));
        assertThat(prenda.getRarity()).isEqualTo(AvatarRarity.COMMON);                // la completa un trigger
    }

    @Test
    void unEstudianteNoEscribeElCatalogo() {
        actuarComoEstudiante(nuevoEstudiante().usuario());
        assertThatThrownBy(() -> comun(() -> escuelas.save(new Location("Escuela falsa"))))
                .satisfies(error -> assertThat(DbErrorCode.of(error)).isEqualTo(DbErrorCode.PERMISSION_DENIED));
    }

    @Test
    void unaFranjaYUnDiaSinAtencion() {
        Schedule franja = admin(() -> {
            UUID escuela = escuelas.save(new Location("Escuela de prueba")).getId();
            UUID carrito = carritos.save(new Cart("Carrito de prueba")).getId();
            return franjas.save(new Schedule(carrito, escuela, "Recreo", 5, LocalTime.of(10, 0), LocalTime.of(11, 30)));
        });
        assertThat(franja.isActive()).isTrue();
        assertThat(franja.getDayOfWeek()).isEqualTo(5);
        assertThat(franja.getEndTime()).isEqualTo(LocalTime.of(11, 30));

        LocalDate dia = LocalDate.now().plusMonths(1);
        UUID suspension = admin(() -> diasSinAtencion.save(
                new ServiceException(dia, null, franja.getId(), "Feriado"))).getId();
        admin(() -> {
            ServiceException leida = diasSinAtencion.findById(suspension).orElseThrow();
            assertThat(leida.getServiceDay()).isEqualTo(dia);
            diasSinAtencion.delete(leida);
            return null;
        });
        assertThat(admin(() -> diasSinAtencion.existsById(suspension))).isFalse();
    }

    @Test
    void lasExistenciasDeUnCarritoTraenUnaFilaPorProducto() {
        UUID carrito = admin(() -> {
            UUID nuevo = carritos.save(new Cart("Carrito con inventario")).getId();
            for (String nombre : List.of("Agua", "Galletas")) {
                Product producto = productos.save(new Product(nombre, BigDecimal.ONE, ProductType.PHYSICAL));
                inventario.save(new CartInventory(nuevo, producto.getId(), 3));
            }
            return nuevo;
        });
        List<InventoryStatusRow> filas = admin(() -> existencias.findByCart(carrito));
        assertThat(filas).extracting(InventoryStatusRow::productName).containsExactly("Agua", "Galletas");
        assertThat(filas).allSatisfy(fila -> {
            assertThat(fila.stock()).isZero();
            assertThat(fila.needsRestock()).isTrue();
        });
    }

    @Test
    void unJuegoNuevoTraeSusTresNivelesYSuDificultadSeAjusta() {
        String codigo = "prueba_" + Long.toString(System.nanoTime(), 36);
        List<GameLevel> creados = admin(() -> {
            juegos.save(new Game(codigo, "Juego de prueba"));
            return niveles.findByGameCodeOrderByLevel(codigo);
        });
        assertThat(creados).extracting(GameLevel::getLevel)
                .containsExactly(GameDifficulty.EASY, GameDifficulty.MEDIUM, GameDifficulty.HARD);

        GameLevel facil = admin(() -> {
            GameLevel leido = niveles.findById(creados.getFirst().getId()).orElseThrow();
            leido.setDifficulty("{\"velocidad\":2}");
            return niveles.save(leido);
        });
        assertThat(facil.getDifficulty()).isEqualTo("{\"velocidad\": 2}");
        assertThat(facil.getVersion()).isEqualTo(1);
    }

    @Test
    void unParametroFueraDeRangoLoRechazaLaBase() {
        assertThatThrownBy(() -> admin(() -> {
            AppSetting tope = parametros.findById("game_daily_coin_cap").orElseThrow();
            tope.setValue("-5");
            return parametros.save(tope);
        })).satisfies(error -> assertThat(DbErrorCode.of(error)).isEqualTo(DbErrorCode.AP016));
    }

    @Test
    void elEstudianteCambiaDeFondoYVota() {
        UUID ana = nuevoEstudiante().usuario();
        UUID eva = nuevoEstudiante().usuario();
        UUID fondo = admin(() -> productos.save(prendaGratis("BACKGROUND"))).getId();   // la reciben todos los estudiantes

        actuarComoEstudiante(ana);
        assertThatThrownBy(() -> comun(() -> prendasPuestas.save(new UserAvatarEquipped(ana, fondo, "BACKGROUND"))))
                .satisfies(error -> assertThat(DbErrorCode.of(error)).isEqualTo(DbErrorCode.AP007));   // ya lleva otro

        comun(() -> {
            prendasPuestas.findByUserId(ana).stream().filter(prenda -> prenda.getSlot().equals("BACKGROUND"))
                    .forEach(prendasPuestas::delete);
            return prendasPuestas.save(new UserAvatarEquipped(ana, fondo, "BACKGROUND"));
        });
        assertThat(comun(() -> prendasPuestas.findByUserId(ana))).extracting(UserAvatarEquipped::getProductId)
                .contains(fondo).hasSize(2);                                          // el fondo y el personaje

        AvatarVote voto = comun(() -> votos.save(new AvatarVote(ana, eva)));
        assertThat(voto.getPeriodMonth().getDayOfMonth()).isEqualTo(1);
    }

    @Test
    void lasVistasSinClaveSeLeenComoRegistros() {
        UUID nadie = UUID.randomUUID();
        admin(() -> {
            // Otras pruebas venden en la misma base: el año que viene todavía no hay ventas.
            assertThat(ingresos.findBetween(LocalDate.now().plusYears(1), LocalDate.now().plusYears(2))).isEmpty();
            assertThat(rankingDeJuegos.findByGame("bloques")).isEmpty();
            assertThat(premios.findByUser(nadie, PageRequest.of(0, 20))).isEmpty();
            assertThat(descuadres.findMismatches()).isEmpty();
            assertThat(deuda.read().getStoreCoinOutstanding()).isNotNull();
            return null;
        });
    }

    private static Product prendaGratis(String espacio) {
        Product prenda = new Product("Prenda de prueba", BigDecimal.ZERO, ProductType.AVATAR_ITEM);
        prenda.setAvatarSlot(espacio);
        prenda.setAvatarAssetKey("prueba_" + Long.toString(System.nanoTime(), 36));
        return prenda;
    }
}
