-- Un paquete de corazones, de giros o de cambios de personaje lleva siempre su cantidad (RF-OPE-02.2).
-- La regla de V1 la dejaba pasar vacía: para PostgreSQL, NULL > 0 no es falso sino desconocido, y un CHECK
-- solo rechaza lo falso. Un cambio de personaje sin cantidad quedaba a la venta en 0,01.
ALTER TABLE products
    DROP CONSTRAINT chk_digital_amount,
    ADD CONSTRAINT chk_digital_amount CHECK (
        (digital_amount IS NOT NULL) = (type IN ('DIGITAL_HEART', 'DIGITAL_SPIN', 'CHARACTER_CHANGE'))
        AND COALESCE(digital_amount, 1) > 0);
