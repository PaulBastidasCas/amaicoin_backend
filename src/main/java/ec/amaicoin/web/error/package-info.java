/**
 * Convierte los errores en respuestas HTTP, en un solo lugar.
 * <p>Clases: DbExceptionHandler (errores de la base, con su código AP0NN), ApiExceptionHandler (los demás),
 * SecurityProblemHandler y ApiException. Todos responden un ProblemDetail con el campo code.
 */
package ec.amaicoin.web.error;
