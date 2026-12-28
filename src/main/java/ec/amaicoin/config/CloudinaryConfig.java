package ec.amaicoin.config;

import com.cloudinary.Cloudinary;
import ec.amaicoin.files.CloudinaryStorage;
import ec.amaicoin.files.FileStorage;
import ec.amaicoin.files.LocalStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/** Dónde se guardan las imágenes: en Cloudinary o, mientras se desarrolla, en la memoria. */
@Configuration(proxyBeanMethods = false)
public class CloudinaryConfig {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryConfig.class);
    private static final int ESPERA_EN_SEGUNDOS = 20;

    @Bean
    FileStorage fileStorage(CloudinaryProperties propiedades) {
        if (StringUtils.hasText(propiedades.url())) {
            Cloudinary cloudinary = new Cloudinary(propiedades.url());
            cloudinary.config.timeout = ESPERA_EN_SEGUNDOS;
            return new CloudinaryStorage(cloudinary);
        }
        if (!propiedades.simulate()) {
            throw new IllegalStateException("Falta CLOUDINARY_URL");
        }
        log.warn("Sin CLOUDINARY_URL: las imágenes se guardan en la memoria y se pierden al reiniciar");
        return new LocalStorage();
    }
}
