import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** Contrato HTTP de los indicadores base de reportes (S4). */

export interface CanalIndicador {
  canal: string;
  reservas: number;
  ingresos: number;
  habitacionesNocheReales: number;
  habitacionesNocheProyectadas: number;
  ingresoAlojamientoReal: number;
  ingresoAlojamientoProyectado: number;
}

export interface TendenciaIndicador {
  fecha: string;
  habitacionesNocheDisponibles: number;
  habitacionesNocheReales: number;
  habitacionesNocheProyectadas: number;
  ingresoAlojamientoReal: number;
  ingresoAlojamientoProyectado: number;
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
  habitacionesNocheDisponibles: number;
  habitacionesNocheReales: number;
  habitacionesNocheProyectadas: number;
  ingresoAlojamientoReal: number;
  ingresoAlojamientoProyectado: number;
  ingresosIncluyenImpuestos: boolean;
  descuentosAplicados: boolean;
  criterioFueraDeServicio: string;
  tendencias: TendenciaIndicador[];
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
