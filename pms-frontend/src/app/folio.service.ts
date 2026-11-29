import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import type { MetodoPago, MovimientoFolio } from './estancia.service';

export interface Comprobante {
  folioId: string;
  estanciaId: string;
  codigoReserva: string;
  habitacion: string;
  estado: string;
  saldo: number;
  llegadaReal: string;
  salidaReal: string | null;
  fiscal: boolean;
  leyenda: string;
  movimientos: MovimientoFolio[];
}

export interface NuevoCargo {
  operacionId: string;
  concepto: string;
  monto: number;
}

export interface NuevoPago {
  operacionId: string;
  metodo: MetodoPago;
  monto: number;
  referencia?: string;
}

@Injectable({ providedIn: 'root' })
export class FolioService {
  private readonly http = inject(HttpClient);

  obtenerPorEstancia(estanciaId: string): Observable<Comprobante> {
    return this.http.get<Comprobante>(`/api/estancias/${estanciaId}/folio`);
  }

  cargo(folioId: string, solicitud: NuevoCargo): Observable<MovimientoFolio> {
    return this.http.post<MovimientoFolio>(`/api/folios/${folioId}/cargos`, solicitud);
  }

  pago(folioId: string, solicitud: NuevoPago): Observable<MovimientoFolio> {
    return this.http.post<MovimientoFolio>(`/api/folios/${folioId}/pagos`, solicitud);
  }

  comprobante(folioId: string): Observable<Comprobante> {
    return this.http.get<Comprobante>(`/api/folios/${folioId}/comprobante`);
  }
}
