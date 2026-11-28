import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export interface Movimiento {
  codigoConfirmacion: string;
  huesped: string;
  habitaciones: string;
  estado: string;
}

export interface Tablero {
  fecha: string;
  habitacionesTotales: number;
  ocupadas: number;
  libres: number;
  porcentajeOcupacion: number;
  porEstadoLimpieza: Record<string, number>;
  llegadas: Movimiento[];
  salidas: Movimiento[];
}

@Injectable({ providedIn: 'root' })
export class TableroService {
  private readonly http = inject(HttpClient);

  consultar(fecha?: string): Observable<Tablero> {
    let parametros = new HttpParams();
    if (fecha) {
      parametros = parametros.set('fecha', fecha);
    }
    return this.http.get<Tablero>('/api/tablero', { params: parametros });
  }
}
