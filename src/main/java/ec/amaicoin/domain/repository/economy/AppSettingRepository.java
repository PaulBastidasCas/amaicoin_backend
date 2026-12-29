package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.AppSetting;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.Collection;
import java.util.List;

public interface AppSettingRepository extends ReadOnlyRepository<AppSetting, String>, SavingRepository<AppSetting> {

    List<AppSetting> findAllByOrderByKey();

    List<AppSetting> findByKeyIn(Collection<String> keys);
}
