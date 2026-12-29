/**
 * Vigila que la API responda a tiempo (RNF-REN-01) y avisa si deja de hacerlo.
 * <p>Clases: RequestMeterFilter y RequestMeter (cuentan cada petición), ApiHealthReport (las resume cada 5 minutos en el
 * registro y escribe a ALERT_EMAIL si algo anda mal), DatabaseLatencyCheck (al encender, cuánto tarda la base en responder) y
 * LoadTestGuard (el perfil de la prueba de carga no arranca con la base de verdad).
 */
package ec.amaicoin.monitor;
