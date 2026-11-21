package mx.edu.itch.usuarios.config;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Cuenta cuantas veces pasa algo en una ventana de tiempo, por clave (por ejemplo "ip|192.168.1.50" o
 * "codigo|15"). Lo usan LimiteIpFilter (peticiones publicas por IP) y VerificacionCorreoService
 * (codigos por cuenta). Igual que el LimitadorPorIp de ms-autenticacion.
 *
 * Vive en memoria: si el micro se reinicia, los contadores empiezan de cero (suficiente para este proyecto).
 */
@Component
public class Limitador {

    /** Si hay mas claves que esto, se limpian las que ya no tienen eventos recientes. */
    private static final int LIMPIAR_DESDE = 5_000;

    private final Map<String, Deque<Long>> eventos = new ConcurrentHashMap<>();
    private final Clock reloj;

    public Limitador() {
        this(Clock.systemUTC());
    }

    Limitador(Clock reloj) {
        this.reloj = reloj;
    }

    /**
     * Registra un evento de esa clave.
     * @return 0 si se permite; si no, cuantos segundos faltan para que se libere un lugar
     */
    public long intentar(String clave, int maximo, long ventanaSegundos) {
        long ahora = reloj.millis();
        long ventanaMs = ventanaSegundos * 1000;
        Deque<Long> lista = eventos.computeIfAbsent(clave, k -> new ArrayDeque<>());
        synchronized (lista) {
            while (!lista.isEmpty() && lista.peekFirst() <= ahora - ventanaMs) {
                lista.pollFirst();
            }
            if (lista.size() >= maximo) {
                long liberaEn = lista.peekFirst() + ventanaMs - ahora;
                return Math.max(1, (liberaEn + 999) / 1000);
            }
            lista.addLast(ahora);
        }
        if (eventos.size() > LIMPIAR_DESDE) {
            limpiar(ahora, ventanaMs);
        }
        return 0;
    }

    private void limpiar(long ahora, long ventanaMs) {
        eventos.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                Long ultima = e.getValue().peekLast();
                return ultima == null || ultima <= ahora - ventanaMs;
            }
        });
    }
}
