package com.rishabh.piyush.genai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class GenaiApplication {

	public static void main(String[] args) {
		SpringApplication.run(GenaiApplication.class, args);
	}

}
