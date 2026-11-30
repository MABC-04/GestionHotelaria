import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** Contrato HTTP de los indicadores base de reportes (S4). */

export interface CanalIndicador {
  canal: string;
  reservas: number;
  ingresos: number;
}

export interface Indicadores {
  desde: string;
  hasta: string;
  moneda: string;
  habitacionesDisponibles: number;
  nochesVendidas: number;
  ocupacionPorcentaje: number;
  ingresos: number;
  adr: number;
  revpar: number;
  cancelaciones: number;
  porCanal: CanalIndicador[];
}

@Injectable({ providedIn: 'root' })
export class ReportesService {
  private readonly http = inject(HttpClient);

  indicadores(desde?: string, hasta?: string): Observable<Indicadores> {
    let parametros = new HttpParams();
    if (desde) parametros = parametros.set('desde', desde);
    if (hasta) parametros = parametros.set('hasta', hasta);
    return this.http.get<Indicadores>('/api/reportes/indicadores', { params: parametros });
  }
}
