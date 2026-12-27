package ec.amaicoin.domain.enums;

/** Qué es un producto y cómo se entrega. Tipo {@code product_type_enum} de la base. */
public enum ProductType {
    /** Dulces, alimentos y bebidas (se retiran en el carrito). */
    PHYSICAL,
    /** Corazones extra de un juego o, sin game_code, de todos los encendidos (digital_amount por unidad). */
    DIGITAL_HEART,
    /** Paquete de giros (digital_amount = giros por unidad). */
    DIGITAL_SPIN,
    /** Personaje, prenda, accesorio, mascota, efecto o fondo. */
    AVATAR_ITEM,
    /** Pase AmaiCoin: abre los premios comprados de la temporada en curso. */
    PASS,
    /** Cambio de personaje comprado (digital_amount = cambios por unidad). */
    CHARACTER_CHANGE
}
