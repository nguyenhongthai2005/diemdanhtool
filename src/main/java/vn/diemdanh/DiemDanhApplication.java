package vn.diemdanh;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class DiemDanhApplication {
    public static void main(String[] args) {
        SpringApplication.run(DiemDanhApplication.class, args);
    }
}
