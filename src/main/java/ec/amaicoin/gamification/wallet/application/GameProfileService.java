package ec.amaicoin.gamification.wallet.application;

import ec.amaicoin.db.api.gamification.GamificationDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.repository.gamification.RewardHistoryRepository;
import ec.amaicoin.domain.repository.gamification.UserGameProfileRepository;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.PageResponse;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Puntos, giros, racha y premios del estudiante (RF-GAM-01), y los ajustes del administrador. */
@Service
@DbRetry
@Transactional
public class GameProfileService {

    private final GamificationDb db;
    private final UserGameProfileRepository perfiles;
    private final RewardHistoryRepository premios;

    public GameProfileService(GamificationDb db, UserGameProfileRepository perfiles, RewardHistoryRepository premios) {
        this.db = db;
        this.perfiles = perfiles;
        this.premios = premios;
    }

    @Transactional(readOnly = true)
    public GameProfile get(UUID userId) {
        return perfiles.findById(userId).map(GameProfile::of).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND", "Esa cuenta no tiene perfil de juego"));
    }

    /** Todo lo que ha ganado, del último premio al primero. */
    @Transactional(readOnly = true)
    public PageResponse<WonPrize> prizes(UUID userId, Pageable pagina) {
        return PageResponse.of(premios.findByUser(userId, pagina), WonPrize::of);
    }

    /** Es falso si ese ajuste ya se había hecho. */
    public boolean adjust(WalletAdjustment ajuste) {
        return db.adjustWallet(ajuste.userId(), ajuste.currency(), ajuste.delta(), ajuste.note(), ajuste.requestKey(),
                ajuste.gameCode());
    }
}
