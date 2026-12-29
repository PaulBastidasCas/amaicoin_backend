/**
 * Declara en cada transacción quién está actuando (app.user_id) y desde qué sesión (app.session_id).
 * <p>Clases: ActorProvider, ActorAwareJpaTransactionManager y TransactionActor (al ingresar y al renovar la sesión).
 */
package ec.amaicoin.db.actor;
