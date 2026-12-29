package com.spectrix.spectrix;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.spectrix.spectrix.config.VisionNProperties;
import com.spectrix.spectrix.config.WebConfig;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;

@SpringBootTest
class SpectrixApplicationTests {

	@Test
	void contextLoads() {
	}

	@Test
	void allowsLocalDashboardOriginsToReadTheApi() {
		var registry = new InspectableCorsRegistry();
		new WebConfig(new VisionNProperties()).addCorsMappings(registry);
		var cors = registry.configurations().get("/api/**");
		for (String origin : List.of(
				"http://localhost:3000",
				"http://127.0.0.1:3000",
				"http://localhost:5173",
				"http://127.0.0.1:5173",
				"http://localhost:5500",
				"http://127.0.0.1:5500")) {
			assertEquals(origin, cors.checkOrigin(origin));
		}
	}

	private static final class InspectableCorsRegistry extends CorsRegistry {
		Map<String, CorsConfiguration> configurations() {
			return getCorsConfigurations();
		}
	}

}
