import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export interface PrecioNoche {
  fecha: string;
  monto: number;
  impuestoPorcentaje: number;
  impuesto: number;
}

export interface HabitacionDisponible {
  habitacionId: string;
  numero: string;
  tipoCodigo: string;
  tipoNombre: string;
  tarifaCodigo: string | null;
  noches: number;
  preciosPorNoche: PrecioNoche[];
  subtotal: number | null;
  impuestos: number | null;
  total: number | null;
  sinPrecio: boolean;
  nochesSinPrecio: string[];
  estanciaValida: boolean;
  estanciaMinima: number | null;
}

export interface Disponibilidad {
  desde: string;
  hasta: string;
  noches: number;
  moneda: string;
  habitaciones: HabitacionDisponible[];
}

@Injectable({ providedIn: 'root' })
export class DisponibilidadService {
  private readonly http = inject(HttpClient);

  consultar(desde: string, hasta: string, tipo?: string): Observable<Disponibilidad> {
    let parametros = new HttpParams().set('desde', desde).set('hasta', hasta);
    if (tipo) {
      parametros = parametros.set('tipo', tipo);
    }
    return this.http.get<Disponibilidad>('/api/disponibilidad', { params: parametros });
  }
}
