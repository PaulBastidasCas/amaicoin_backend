package ec.amaicoin;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class AmaicoinApplication {

    public static void main(String[] args) {
        SpringApplication.run(AmaicoinApplication.class, args);
    }
}
