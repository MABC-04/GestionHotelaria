const CLAVE_CREDENCIALES = 'pms.publico.credenciales';
const CLAVE_CHECKOUT = 'pms.publico.clave-checkout';

export interface CredencialesReservaPublica {
  pago: string;
  consulta: string;
}

/**
 * Conserva únicamente las credenciales necesarias para sobrevivir a la
 * redirección de Stripe. Nunca se guardan sesiones públicas ni tokens en URLs.
 */
export function guardarCredencialesReserva(credenciales: CredencialesReservaPublica): void {
  sessionStorage.setItem(CLAVE_CREDENCIALES, JSON.stringify(credenciales));
}

export function leerCredencialesReserva(): CredencialesReservaPublica | null {
  try {
    const valor = sessionStorage.getItem(CLAVE_CREDENCIALES);
    if (!valor) return null;
    const datos = JSON.parse(valor) as Partial<CredencialesReservaPublica>;
    return typeof datos.pago === 'string' && typeof datos.consulta === 'string'
      ? { pago: datos.pago, consulta: datos.consulta }
      : null;
  } catch {
    return null;
  }
}

/** Un estado terminal impide nuevos cobros: se elimina la credencial de pago. */
export function olvidarCredencialPago(): void {
  const actuales = leerCredencialesReserva();
  if (actuales) {
    guardarCredencialesReserva({ pago: '', consulta: actuales.consulta });
  }
  sessionStorage.removeItem(CLAVE_CHECKOUT);
}

/** Conserva la clave del checkout para reintentos idempotentes tras la redirección. */
export function guardarClaveCheckout(clave: string): void {
  sessionStorage.setItem(CLAVE_CHECKOUT, clave);
}

export function leerClaveCheckout(): string {
  return sessionStorage.getItem(CLAVE_CHECKOUT) ?? '';
}

export function limpiarCredencialesReserva(): void {
  sessionStorage.removeItem(CLAVE_CREDENCIALES);
  sessionStorage.removeItem(CLAVE_CHECKOUT);
}
