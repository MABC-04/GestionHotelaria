import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export interface MovimientoFolio {
  id: string;
  operacionId: string;
  tipo: string;
  concepto: string | null;
  metodo: MetodoPago | null;
  referencia: string | null;
  monto: number;
  fecha: string;
}

export type MetodoPago = 'EFECTIVO' | 'TARJETA' | 'TRANSFERENCIA' | 'DEPOSITO';

export interface Estancia {
  id: string;
  reserva: {
    id: string;
    codigoConfirmacion: string;
    estado: string;
    fechaEntrada: string;
    fechaSalida: string;
  };
  habitacion: { id: string; numero: string; estadoLimpieza: string };
  llegadaReal: string;
  salidaReal: string | null;
  folioId: string;
  estadoFolio: string;
  saldo: number;
  movimientos: MovimientoFolio[];
}

export interface CheckOut {
  motivoSalidaTardia?: string | null;
  motivoSaldoPendiente?: string | null;
}

@Injectable({ providedIn: 'root' })
export class EstanciaService {
  private readonly http = inject(HttpClient);

  listar(): Observable<Estancia[]> {
    return this.http.get<Estancia[]>('/api/estancias');
  }

  obtener(id: string): Observable<Estancia> {
    return this.http.get<Estancia>(`/api/estancias/${id}`);
  }

  checkOut(id: string, solicitud: CheckOut): Observable<Estancia> {
    return this.http.post<Estancia>(`/api/estancias/${id}/check-out`, solicitud);
  }
}
