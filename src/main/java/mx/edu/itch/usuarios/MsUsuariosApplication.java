package mx.edu.itch.usuarios;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class MsUsuariosApplication {

	public static void main(String[] args) {
		// Todas las fechas y horas en hora local de Mexico (contrato, seccion 2)
		TimeZone.setDefault(TimeZone.getTimeZone("America/Mexico_City"));
		SpringApplication.run(MsUsuariosApplication.class, args);
	}

}
