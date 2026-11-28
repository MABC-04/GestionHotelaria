import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';

export interface UsuarioSesion {
  token: string;
  tipo: string;
  nombreUsuario: string;
  id: string;
  permisos: string[];
}

const CLAVE_SESION = 'pms.sesion';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);

  readonly sesion = signal<UsuarioSesion | null>(this.leer());
  readonly autenticado = computed(() => this.sesion() !== null);

  login(nombreUsuario: string, clave: string): Observable<UsuarioSesion> {
    return this.http
      .post<UsuarioSesion>('/api/auth/login', { nombreUsuario, clave })
      .pipe(
        tap((sesion) => {
          sessionStorage.setItem(CLAVE_SESION, JSON.stringify(sesion));
          this.sesion.set(sesion);
        }),
      );
  }

  logout(): void {
    sessionStorage.removeItem(CLAVE_SESION);
    this.sesion.set(null);
  }

  tienePermiso(permiso: string): boolean {
    return this.sesion()?.permisos.includes(permiso) ?? false;
  }

  private leer(): UsuarioSesion | null {
    try {
      const guardado = sessionStorage.getItem(CLAVE_SESION);
      return guardado ? (JSON.parse(guardado) as UsuarioSesion) : null;
    } catch {
      return null;
    }
  }
}
