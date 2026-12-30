package ec.amaicoin.economy.pass.application;

import ec.amaicoin.db.api.economy.PassMissionRow;
import ec.amaicoin.db.api.economy.PassRewardRow;
import ec.amaicoin.db.api.economy.PassRow;
import ec.amaicoin.domain.enums.AvatarRarity;
import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.domain.enums.PassMissionKind;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * La temporada en curso para un estudiante. {@code level} son los niveles que ya completó: va en el siguiente.
 * {@code premium}: si tiene el Pase comprado. Se compra en un pedido, con {@code productId}, mientras {@code onSale}.
 */
public record PassInfo(UUID seasonId, int number, String name, LocalDate startsOn, LocalDate endsOn, int daysLeft,
        int level, boolean premium, UUID productId, BigDecimal price, BigDecimal coinPrice, boolean onSale,
        LocalDate saleEndsOn, List<Step> levels) {

    /** Un nivel. Solo cuentan las misiones de aquel en que va, y basta cumplir {@code missionsRequired}. */
    public record Step(int level, int missionsRequired, boolean completed, List<Mission> missions, Reward free,
            Reward premium) {
    }

    /** Si {@code available} es falso, su juego está apagado o su producto no se vende: esa misión no se exige. */
    public record Mission(UUID id, String title, PassMissionKind kind, int progress, int target, boolean completed,
            boolean available, String gameCode, GameDifficulty gameLevel, UUID productId, String productName,
            BigDecimal minOrderUsd) {

        static Mission of(PassMissionRow m) {
            return new Mission(m.missionId(), m.title(), m.kind(), m.progress(), m.target(), m.isCompleted(),
                    m.isAvailable(), m.gameCode(), m.gameLevel(), m.productId(), m.productName(), m.minOrderUsd());
        }
    }

    /** {@code duplicateTc}: lo que recibió a cambio porque ya tenía esa prenda. */
    public record Reward(UUID productId, String productName, String imageUrl, String assetKey, AvatarRarity rarity,
            Integer units, BigDecimal storeCoin, boolean granted, BigDecimal duplicateTc) {

        static Reward of(PassRewardRow p) {
            return new Reward(p.productId(), p.productName(), p.imageUrl(), p.avatarAssetKey(), p.rarity(), p.units(),
                    p.storeCoin(), p.isGranted(), p.duplicateTc());
        }
    }

    static PassInfo of(PassRow t, List<Step> niveles) {
        return new PassInfo(t.seasonId(), t.seasonNumber(), t.seasonName(), t.startsOn(), t.endsOn(), t.daysLeft(),
                t.level(), t.hasPremium(), t.productId(), t.price(), t.coinPrice(), t.onSale(), t.saleEndsOn(), niveles);
    }
}
