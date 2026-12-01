import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { cartApi } from '../api/endpoints';
import type { Cart } from '../api/types';
import { useAuth } from '../auth/AuthContext';

interface CartState {
  cart: Cart | null;
  /** Replaces the shared cart with a server response. */
  setCart: (cart: Cart | null) => void;
  refresh: () => Promise<void>;
}

const CartContext = createContext<CartState | null>(null);

export function CartProvider({ children }: { children: ReactNode }) {
  const { user } = useAuth();
  const [cart, setCart] = useState<Cart | null>(null);
  const userId = user?.id;

  const refresh = useCallback(async () => {
    setCart(await cartApi.get());
  }, []);

  useEffect(() => {
    if (!userId) {
      setCart(null);
      return;
    }
    // The badge is optional: the cart page reports loading errors itself.
    refresh().catch(() => setCart(null));
  }, [userId, refresh]);

  const value = useMemo(() => ({ cart, setCart, refresh }), [cart, refresh]);
  return <CartContext.Provider value={value}>{children}</CartContext.Provider>;
}

export function useCart() {
  const context = useContext(CartContext);
  if (!context) throw new Error('useCart must be used inside CartProvider');
  return context;
}
