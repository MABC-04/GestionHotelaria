import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, of, throwError } from 'rxjs';

/** Contrato HTTP del perfil del huésped (S4). */

export interface EstanciaAnterior {
  codigoConfirmacion: string;
  fechaEntrada: string;
  fechaSalida: string;
  estado: string;
  numeroHabitacion: string | null;
  total: number;
}

export interface Perfil {
  nombre: string;
  notas: string | null;
  preferencias?: string | null;
  consentimientoDatos: boolean;
  solicitudSupresion: boolean;
  datosAnonimizados: boolean;
  estanciasAnteriores: EstanciaAnterior[];
}

export interface ActualizarPerfil {
  notas: string | null;
  preferencias?: string | null;
}

@Injectable({ providedIn: 'root' })
export class HuespedService {
  private readonly http = inject(HttpClient);

  /** Un 404 significa «no hay reserva/perfil»; cualquier otro fallo se propaga. */
  perfil(reservaId: string): Observable<Perfil | null> {
    return this.http
      .get<Perfil>(`/api/reservas/${reservaId}/perfil`)
      .pipe(catchError((fallo: HttpErrorResponse) => this.sinContenido<Perfil>(fallo)));
  }

  actualizarPerfil(reservaId: string, cambios: ActualizarPerfil): Observable<Perfil> {
    return this.http.put<Perfil>(`/api/reservas/${reservaId}/perfil`, cambios);
  }

  private sinContenido<T>(fallo: HttpErrorResponse): Observable<T | null> {
    return fallo.status === 404 ? of(null) : throwError(() => fallo);
  }
}
