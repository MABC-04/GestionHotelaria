import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import type { Estancia } from './estancia.service';

export interface LineaReserva {
  habitacionId: string;
  numero: string;
  tarifaCodigo: string;
  fechaEntrada: string;
  fechaSalida: string;
  noches: number;
  precioTotal: number;
}

export interface ReservaResumen {
  id: string;
  codigoConfirmacion: string;
  fechaEntrada: string;
  fechaSalida: string;
  estado: string;
  titular: string;
  habitacion: string;
  total: number;
}

export interface ReservaDetalle extends ReservaResumen {
  adultos: number;
  ninos: number;
  descuentoPorcentaje: number;
  tipoGarantia: string;
  horaLimiteLlegada: string | null;
  politicaCancelacion: string;
  cargoCancelacion: number;
  motivoCancelacion: string | null;
  lineas: LineaReserva[];
  estadoPago: string | null;
  estadoPreRegistro: string | null;
  estadoNotificaciones: string | null;
}

export interface CrearReserva {
  retencionId: string;
  habitacionId: string;
  fechaEntrada: string;
  fechaSalida: string;
  titularId: string;
  adultos: number;
  ninos: number;
  descuentoPorcentaje: number;
  tipoGarantia: string;
  aprobacion?: { aprobadoPor: string; porcentajeAprobado: number; justificacion: string };
}

export interface Cancelacion {
  id: string;
  estado: string;
  cargo: number;
}

export interface ResultadoNoShow {
  reservaId: string;
  estado: string;
  modalidad: string;
  fechaOperativa: string;
  cargoSegunPolitica: number;
  cargoPendiente: number;
  registradoEn: string;
}

@Injectable({ providedIn: 'root' })
export class ReservaService {
  private readonly http = inject(HttpClient);

  listar(desde?: string, hasta?: string, estado?: string): Observable<ReservaResumen[]> {
    let parametros = new HttpParams();
    if (desde) parametros = parametros.set('desde', desde);
    if (hasta) parametros = parametros.set('hasta', hasta);
    if (estado) parametros = parametros.set('estado', estado);
    return this.http.get<ReservaResumen[]>('/api/reservas', { params: parametros });
  }

  obtener(id: string): Observable<ReservaDetalle> {
    return this.http.get<ReservaDetalle>(`/api/reservas/${id}`);
  }

  crear(solicitud: CrearReserva): Observable<ReservaDetalle> {
    return this.http.post<ReservaDetalle>('/api/reservas', solicitud);
  }

  confirmar(id: string): Observable<ReservaDetalle> {
    return this.http.post<ReservaDetalle>(`/api/reservas/${id}/confirmar`, {});
  }

  checkIn(
    id: string,
    solicitud: { motivoLlegadaAnticipada?: string | null; motivoEstadoHabitacion?: string | null },
  ): Observable<Estancia> {
    return this.http.post<Estancia>(`/api/reservas/${id}/check-in`, solicitud);
  }

  cancelar(id: string, motivo: string): Observable<Cancelacion> {
    return this.http.post<Cancelacion>(`/api/reservas/${id}/cancelar`, { motivo });
  }

  /** No-show manual: la clave idempotente evita duplicar el cargo. */
  registrarNoShow(id: string, clave: string): Observable<ResultadoNoShow> {
    return this.http.post<ResultadoNoShow>(`/api/reservas/${id}/no-show`, null, {
      headers: { 'Idempotency-Key': clave },
    });
  }
}
