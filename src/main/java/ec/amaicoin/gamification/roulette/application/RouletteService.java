package ec.amaicoin.gamification.roulette.application;

import ec.amaicoin.db.api.gamification.GamificationDb;
import ec.amaicoin.db.api.gamification.SpinRow;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.gamification.RoulettePrize;
import ec.amaicoin.domain.repository.gamification.RouletteOddsRepository;
import ec.amaicoin.domain.repository.gamification.RoulettePrizeRepository;
import ec.amaicoin.domain.repository.gamification.RouletteSpinRepository;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.PageResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** La ruleta (RF-GAM-02). El sorteo ocurre en la base; la PWA solo anima el resultado. */
@Service
@DbRetry
@Transactional
public class RouletteService {

    private final GamificationDb db;
    private final RouletteOddsRepository probabilidades;
    private final RouletteSpinRepository giros;
    private final RoulettePrizeRepository premios;

    public RouletteService(GamificationDb db, RouletteOddsRepository probabilidades, RouletteSpinRepository giros,
            RoulettePrizeRepository premios) {
        this.db = db;
        this.probabilidades = probabilidades;
        this.giros = giros;
        this.premios = premios;
    }

    /** Del premio más probable al menos probable. */
    @Transactional(readOnly = true)
    public List<PrizeOdds> odds() {
        return probabilidades.findAllByOrderByProbabilityPctDesc().stream().map(PrizeOdds::of).toList();
    }

    /** @param extra gasta un giro del saldo; si no, usa el gratis del día */
    public SpinRow spin(UUID userId, boolean extra) {
        return db.spinRoulette(userId, extra);
    }

    /** Sirve también para saber qué salió si se cortó la conexión al girar. */
    @Transactional(readOnly = true)
    public PageResponse<PastSpin> history(UUID userId, Pageable pagina) {
        return PageResponse.of(giros.findByUserIdOrderByCreatedAtDesc(userId, pagina), PastSpin::of);
    }

    @Transactional(readOnly = true)
    public PageResponse<PrizeDetail> prizes(Pageable pagina) {
        return PageResponse.of(premios.findAllByOrderByWeightDesc(pagina), PrizeDetail::of);
    }

    public PrizeDetail create(PrizeData datos) {
        return guardar(new RoulettePrize(datos.label(), datos.weight()), datos);
    }

    /** Un premio no se borra, porque hay giros que lo citan: se desactiva. */
    public PrizeDetail update(UUID id, PrizeData datos) {
        return guardar(premios.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "PRIZE_NOT_FOUND", "Ese premio no existe")), datos);
    }

    private PrizeDetail guardar(RoulettePrize premio, PrizeData datos) {
        premio.setLabel(datos.label().strip());
        premio.setTier(datos.tier());
        premio.setProductId(datos.productId());
        premio.setQuantity(datos.quantity());
        premio.setWeight(datos.weight());
        premio.setActive(datos.active());
        return PrizeDetail.of(premios.save(premio));
    }
}
