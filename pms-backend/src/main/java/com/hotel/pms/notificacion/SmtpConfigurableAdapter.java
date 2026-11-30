package com.hotel.pms.notificacion;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.net.ssl.SSLSocketFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Adaptador SMTP mínimo para Mailpit/relays aislados. Si no hay host, falla de
 * forma reintentable. No contiene credenciales ni escribe destinatarios al log.
 */
@Component
public class SmtpConfigurableAdapter implements CanalCorreo {
    private final String host;
    private final int puerto;
    private final String remitente;
    private final String usuario;
    private final String clave;
    private final boolean tls;

    public SmtpConfigurableAdapter(
            @Value("${PMS_SMTP_HOST:}") String host,
            @Value("${PMS_SMTP_PORT:0}") int puerto,
            @Value("${PMS_SMTP_REMITENTE:no-responder@example.invalid}") String remitente,
            @Value("${PMS_SMTP_USUARIO:}") String usuario,
            @Value("${PMS_SMTP_CLAVE:}") String clave,
            @Value("${PMS_SMTP_TLS:true}") boolean tls) {
        this.host = host;
        this.puerto = puerto;
        this.remitente = remitente;
        this.usuario = usuario;
        this.clave = clave;
        this.tls = tls;
    }

    @Override
    public void enviar(String destinatario, String asunto, String cuerpo) {
        if (host.isBlank()) {
            throw new IllegalStateException("SMTP no configurado");
        }
        boolean local = "localhost".equalsIgnoreCase(host)
                || "127.0.0.1".equals(host) || "::1".equals(host);
        if (!tls && !local) {
            throw new IllegalStateException("SMTP remoto exige TLS");
        }
        try (Socket socket = tls
                ? SSLSocketFactory.getDefault().createSocket()
                : new Socket()) {
            socket.connect(new InetSocketAddress(host, puerto), 5_000);
            socket.setSoTimeout(5_000);
            var entrada = new BufferedReader(new InputStreamReader(
                    socket.getInputStream(), StandardCharsets.US_ASCII));
            var salida = new BufferedWriter(new OutputStreamWriter(
                    socket.getOutputStream(), StandardCharsets.US_ASCII));
            esperar(entrada, 220);
            comando(salida, entrada, "EHLO pms.local", 250);
            if (!usuario.isBlank()) {
                comando(salida, entrada, "AUTH LOGIN", 334);
                comando(salida, entrada, Base64.getEncoder().encodeToString(
                        usuario.getBytes(StandardCharsets.UTF_8)), 334);
                comando(salida, entrada, Base64.getEncoder().encodeToString(
                        clave.getBytes(StandardCharsets.UTF_8)), 235);
            }
            comando(salida, entrada, "MAIL FROM:<" + remitente + ">", 250);
            comando(salida, entrada, "RCPT TO:<" + destinatario + ">", 250);
            comando(salida, entrada, "DATA", 354);
            escribir(salida, "From: " + remitente);
            escribir(salida, "To: " + destinatario);
            escribir(salida, "Subject: =?UTF-8?B?"
                    + Base64.getEncoder().encodeToString(
                            asunto.getBytes(StandardCharsets.UTF_8)) + "?=");
            escribir(salida, "Content-Type: text/plain; charset=UTF-8");
            escribir(salida, "Content-Transfer-Encoding: base64");
            escribir(salida, "");
            escribir(salida, Base64.getMimeEncoder(76, "\r\n".getBytes(StandardCharsets.US_ASCII))
                    .encodeToString(cuerpo.getBytes(StandardCharsets.UTF_8)));
            escribir(salida, ".");
            salida.flush();
            esperar(entrada, 250);
            comando(salida, entrada, "QUIT", 221);
        } catch (IOException ex) {
            throw new IllegalStateException("Fallo temporal SMTP", ex);
        }
    }

    private static void comando(BufferedWriter salida, BufferedReader entrada,
            String texto, int codigo) throws IOException {
        escribir(salida, texto);
        salida.flush();
        esperar(entrada, codigo);
    }

    private static void escribir(BufferedWriter salida, String texto) throws IOException {
        salida.write(texto);
        salida.write("\r\n");
    }

    private static void esperar(BufferedReader entrada, int esperado) throws IOException {
        String linea;
        do {
            linea = entrada.readLine();
            if (linea == null || linea.length() < 3) {
                throw new IOException("Respuesta SMTP incompleta");
            }
        } while (linea.length() > 3 && linea.charAt(3) == '-');
        if (!linea.startsWith(Integer.toString(esperado))) {
            throw new IOException("Respuesta SMTP inesperada");
        }
    }
}
