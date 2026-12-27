package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.Product;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;

public interface ProductRepository extends ReadOnlyRepository<Product, UUID>, SavingRepository<Product> {
}
