import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export interface BusquedaPublica {
  fechaEntrada: string;
  fechaSalida: string;
  adultos: number;
  ninos: number;
  tipoCodigo?: string | null;
}

export interface OpcionPublica {
  tipoCodigo: string;
  tipoNombre: string;
  tarifaCodigo: string;
  politicaCodigo: string;
  estanciaMinima: number;
  estanciaMaxima: number;
  cierreLlegadaDias: number;
  cierreSalidaDias: number;
  disponibles: number;
  subtotal: number;
  impuestos: number;
  total: number;
  moneda: string;
}

export interface DisponibilidadPublica {
  fechaEntrada: string;
  fechaSalida: string;
  noches: number;
  opciones: OpcionPublica[];
}

export interface RetencionPublica {
  estado: string;
  segundosRestantes: number;
  fechaEntrada: string;
  fechaSalida: string;
  tipoCodigo: string;
}

export interface SesionPublica {
  token: string;
  esquemaAutorizacion: string;
  retencion: RetencionPublica;
}

export interface DatosHuespedPublico {
  nombre: string;
  correo: string;
  telefono: string | null;
  adultos: number;
  ninos: number;
  aceptaTratamientoDatos: boolean;
  aceptaComunicaciones: boolean;
}

export interface ReservaPublicaCreada {
  estado: string;
  total: number;
  moneda: string;
  credencialPago: string;
  credencialConsulta: string;
}

export interface EstadoReservaPublica {
  estado: string;
  codigoConfirmacion: string | null;
  estadoComunicacion: string;
}

export interface CheckoutPublico {
  estado: string;
  urlCheckout: string;
  importe: number;
  moneda: string;
}

export interface PreRegistroPublico {
  estado: string;
  llegadaEstimada: string | null;
  aceptaCondiciones: boolean;
  versionTerminos: string | null;
}

export interface CompletarPreRegistroPublico {
  llegadaEstimada: string | null;
  aceptaCondiciones: boolean;
  versionTerminos: string;
}

/** Credenciales públicas en memoria; nunca se envían como JWT ni por URL. */
export function autorizacionPublica(token: string): HttpHeaders {
  return new HttpHeaders({ Authorization: `Publico ${token}` });
}

export function idempotencia(clave: string): HttpHeaders {
  return new HttpHeaders({ 'Idempotency-Key': clave });
}

@Injectable({ providedIn: 'root' })
export class PublicoService {
  private readonly http = inject(HttpClient);

  disponibilidad(busqueda: BusquedaPublica): Observable<DisponibilidadPublica> {
    return this.http.get<DisponibilidadPublica>('/api/publico/disponibilidad', {
      params: {
        fechaEntrada: busqueda.fechaEntrada,
        fechaSalida: busqueda.fechaSalida,
        adultos: busqueda.adultos,
        ninos: busqueda.ninos,
        ...(busqueda.tipoCodigo ? { tipo: busqueda.tipoCodigo } : {}),
      },
    });
  }

  crearSesion(busqueda: BusquedaPublica): Observable<SesionPublica> {
    return this.http.post<SesionPublica>('/api/publico/sesiones', busqueda);
  }

  confirmarRetencion(token: string, clave: string): Observable<RetencionPublica> {
    return this.http.post<RetencionPublica>(
      '/api/publico/retenciones',
      null,
      { headers: autorizacionPublica(token).set('Idempotency-Key', clave) },
    );
  }

  retencionActual(token: string): Observable<RetencionPublica> {
    return this.http.get<RetencionPublica>('/api/publico/retenciones/actual', {
      headers: autorizacionPublica(token),
    });
  }

  liberarRetencion(token: string, clave: string): Observable<RetencionPublica> {
    return this.http.delete<RetencionPublica>('/api/publico/retenciones/actual', {
      headers: autorizacionPublica(token).set('Idempotency-Key', clave),
    });
  }

  crearReserva(
    token: string,
    clave: string,
    datos: DatosHuespedPublico,
  ): Observable<ReservaPublicaCreada> {
    return this.http.post<ReservaPublicaCreada>('/api/publico/reservas', datos, {
      headers: autorizacionPublica(token).set('Idempotency-Key', clave),
    });
  }

  estadoReserva(token: string): Observable<EstadoReservaPublica> {
    return this.http.get<EstadoReservaPublica>('/api/publico/reservas/estado', {
      headers: autorizacionPublica(token),
    });
  }

  crearCheckout(token: string, clave: string): Observable<CheckoutPublico> {
    return this.http.post<CheckoutPublico>('/api/publico/pagos/checkout', null, {
      headers: autorizacionPublica(token).set('Idempotency-Key', clave),
    });
  }

  consultarPreRegistro(token: string): Observable<PreRegistroPublico> {
    return this.http.get<PreRegistroPublico>('/api/publico/pre-registros', {
      headers: autorizacionPublica(token),
    });
  }

  completarPreRegistro(
    token: string,
    clave: string,
    datos: CompletarPreRegistroPublico,
  ): Observable<PreRegistroPublico> {
    return this.http.put<PreRegistroPublico>('/api/publico/pre-registros', datos, {
      headers: autorizacionPublica(token).set('Idempotency-Key', clave),
    });
  }
}
