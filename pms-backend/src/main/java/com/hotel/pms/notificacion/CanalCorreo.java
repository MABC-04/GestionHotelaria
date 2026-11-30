package com.hotel.pms.notificacion;

public interface CanalCorreo {
    void enviar(String destinatario, String asunto, String cuerpo);
}
