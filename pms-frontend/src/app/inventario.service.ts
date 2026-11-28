import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** Habitación del inventario (contrato de `GET /api/habitaciones`). */
export interface Habitacion {
  id: string;
  tipoId: string;
  numero: string;
  piso: number;
  tipoCodigo: string;
  tipoNombre: string;
  estadoLimpieza: string;
  fueraDeServicio: boolean;
}

@Injectable({ providedIn: 'root' })
export class InventarioService {
  private readonly http = inject(HttpClient);

  habitaciones(): Observable<Habitacion[]> {
    return this.http.get<Habitacion[]>('/api/habitaciones');
  }
}
