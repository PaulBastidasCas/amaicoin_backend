package ec.amaicoin.domain.entity.commerce;

import ec.amaicoin.domain.enums.AvatarRarity;
import ec.amaicoin.domain.enums.ProductType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Catálogo: físicos, corazones, giros, personajes y prendas del avatar, cambio de personaje y el Pase. Escritura:
 * JPA (ADMIN), auditada.
 * <p>El precio de un especial, la rareza de una prenda y las marcas de un marco los completa la base al guardar.
 */
@Entity
@DynamicUpdate
@Table(name = "products")
public class Product {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    @Column(name = "name")
    private String name;

    @Column(name = "description")
    private String description;

    @Column(name = "image_url")
    private String imageUrl;

    @Column(name = "price")
    private BigDecimal price;

    @Column(name = "coin_price")
    private BigDecimal coinPrice;

    @Column(name = "unit_cost")
    private BigDecimal unitCost;

    @Column(name = "points_reward")
    private Integer pointsReward;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "type", updatable = false)
    private ProductType type;

    @Column(name = "digital_amount")
    private Integer digitalAmount;

    @Column(name = "game_code")
    private String gameCode;

    @Column(name = "avatar_slot")
    private String avatarSlot;

    @Column(name = "avatar_asset_key")
    private String avatarAssetKey;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "rarity")
    private AvatarRarity rarity;

    @Column(name = "max_supply")
    private Integer maxSupply;

    @Column(name = "is_exclusive")
    private boolean isExclusive;

    @Column(name = "is_special")
    private boolean isSpecial;

    @Column(name = "requires_promotion")
    private boolean requiresPromotion;

    @Column(name = "members_only")
    private boolean membersOnly;

    @Column(name = "pass_only")
    private boolean passOnly;

    @Column(name = "is_active")
    private boolean isActive = true;

    @Version
    @Column(name = "version")
    private long version;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected Product() {
    }

    /** El tipo no cambia después. */
    public Product(String name, BigDecimal price, ProductType type) {
        this.name = name;
        this.price = price;
        this.type = type;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public void setCoinPrice(BigDecimal coinPrice) {
        this.coinPrice = coinPrice;
    }

    public void setUnitCost(BigDecimal unitCost) {
        this.unitCost = unitCost;
    }

    public void setPointsReward(Integer pointsReward) {
        this.pointsReward = pointsReward;
    }

    public void setDigitalAmount(Integer digitalAmount) {
        this.digitalAmount = digitalAmount;
    }

    /** El juego de unos corazones no cambia después de crearlos (AP002). */
    public void setGameCode(String gameCode) {
        this.gameCode = gameCode;
    }

    public void setAvatarSlot(String avatarSlot) {
        this.avatarSlot = avatarSlot;
    }

    public void setAvatarAssetKey(String avatarAssetKey) {
        this.avatarAssetKey = avatarAssetKey;
    }

    public void setRarity(AvatarRarity rarity) {
        this.rarity = rarity;
    }

    public void setMaxSupply(Integer maxSupply) {
        this.maxSupply = maxSupply;
    }

    public void setExclusive(boolean exclusive) {
        this.isExclusive = exclusive;
    }

    public void setSpecial(boolean special) {
        this.isSpecial = special;
    }

    public void setRequiresPromotion(boolean requiresPromotion) {
        this.requiresPromotion = requiresPromotion;
    }

    public void setMembersOnly(boolean membersOnly) {
        this.membersOnly = membersOnly;
    }

    /** No cambia después de crear el producto (AP002). */
    public void setPassOnly(boolean passOnly) {
        this.passOnly = passOnly;
    }

    public void setActive(boolean active) {
        this.isActive = active;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public BigDecimal getCoinPrice() {
        return coinPrice;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public Integer getPointsReward() {
        return pointsReward;
    }

    public ProductType getType() {
        return type;
    }

    public Integer getDigitalAmount() {
        return digitalAmount;
    }

    public String getGameCode() {
        return gameCode;
    }

    public String getAvatarSlot() {
        return avatarSlot;
    }

    public String getAvatarAssetKey() {
        return avatarAssetKey;
    }

    public AvatarRarity getRarity() {
        return rarity;
    }

    public Integer getMaxSupply() {
        return maxSupply;
    }

    public boolean isExclusive() {
        return isExclusive;
    }

    public boolean isSpecial() {
        return isSpecial;
    }

    public boolean isRequiresPromotion() {
        return requiresPromotion;
    }

    public boolean isMembersOnly() {
        return membersOnly;
    }

    public boolean isPassOnly() {
        return passOnly;
    }

    public boolean isActive() {
        return isActive;
    }

    public long getVersion() {
        return version;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
