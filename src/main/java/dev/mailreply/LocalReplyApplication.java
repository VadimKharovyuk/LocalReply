package dev.mailreply;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class LocalReplyApplication {

    public static void main(String[] args) {
        SpringApplication.run(LocalReplyApplication.class, args);
    }

}
