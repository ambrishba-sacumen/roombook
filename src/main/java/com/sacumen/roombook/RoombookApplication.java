package com.sacumen.roombook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class RoombookApplication {

	public static void main(String[] args) {
		SpringApplication.run(RoombookApplication.class, args);
	}

}
