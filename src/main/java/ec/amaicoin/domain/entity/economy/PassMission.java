package ec.amaicoin.domain.entity.economy;

import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.domain.enums.PassMissionKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Misiones de cada nivel del Pase: jugar, ganar o comprar. Escritura: JPA (ADMIN), auditada; empezada la temporada,
 * solo se hacen más fáciles.
 */
@Entity
@DynamicUpdate
@Table(name = "pass_missions")
public class PassMission {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    @Column(name = "season_id", updatable = false)
    private UUID seasonId;

    @Column(name = "level")
    private int level;

    @Column(name = "title")
    private String title;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "kind")
    private PassMissionKind kind;

    @Column(name = "target")
    private int target;

    @Column(name = "game_code")
    private String gameCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "game_level")
    private GameDifficulty gameLevel;

    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "min_order_usd")
    private BigDecimal minOrderUsd;

    @Column(name = "sort_order")
    private int sortOrder;

    /** Lo usa Hibernate. */
    protected PassMission() {
    }

    public PassMission(UUID seasonId, int level, String title, PassMissionKind kind, int target) {
        this.seasonId = seasonId;
        this.level = level;
        this.title = title;
        this.kind = kind;
        this.target = target;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public void setKind(PassMissionKind kind) {
        this.kind = kind;
    }

    public void setTarget(int target) {
        this.target = target;
    }

    public void setGameCode(String gameCode) {
        this.gameCode = gameCode;
    }

    public void setGameLevel(GameDifficulty gameLevel) {
        this.gameLevel = gameLevel;
    }

    public void setProductId(UUID productId) {
        this.productId = productId;
    }

    public void setMinOrderUsd(BigDecimal minOrderUsd) {
        this.minOrderUsd = minOrderUsd;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSeasonId() {
        return seasonId;
    }

    public int getLevel() {
        return level;
    }

    public String getTitle() {
        return title;
    }

    public PassMissionKind getKind() {
        return kind;
    }

    public int getTarget() {
        return target;
    }

    public String getGameCode() {
        return gameCode;
    }

    public GameDifficulty getGameLevel() {
        return gameLevel;
    }

    public UUID getProductId() {
        return productId;
    }

    public BigDecimal getMinOrderUsd() {
        return minOrderUsd;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
