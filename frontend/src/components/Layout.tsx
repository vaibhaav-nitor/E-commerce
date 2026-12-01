import { useState } from 'react';
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { useCart } from '../cart/CartContext';

export function Layout() {
  const { user, isAdmin, logout } = useAuth();
  const { cart } = useCart();
  const location = useLocation();
  // The menu is open only for the page it was opened on, so navigating closes it.
  const [openOn, setOpenOn] = useState<string | null>(null);
  const open = openOn === location.pathname;

  return (
    <>
      <nav className="navbar navbar-expand-lg navbar-dark app-nav">
        <div className="container">
          <Link className="navbar-brand" to="/">TestMart</Link>
          <button type="button" className="navbar-toggler" aria-label="Toggle navigation" aria-expanded={open}
            onClick={() => setOpenOn(open ? null : location.pathname)}>
            <span className="navbar-toggler-icon" />
          </button>
          <div className={`collapse navbar-collapse${open ? ' show' : ''}`}>
            <ul className="navbar-nav me-auto">
              <li className="nav-item"><NavLink className="nav-link" to="/products">Products</NavLink></li>
              {user && <li className="nav-item"><NavLink className="nav-link" to="/orders">My orders</NavLink></li>}
              {isAdmin && <li className="nav-item"><NavLink className="nav-link" to="/admin">Admin</NavLink></li>}
            </ul>
            <ul className="navbar-nav align-items-lg-center">
              <li className="nav-item">
                <NavLink className="nav-link" to="/cart" data-testid="nav-cart">
                  Cart
                  {cart && cart.itemCount > 0 && (
                    <span className="badge text-bg-light ms-1" data-testid="cart-count">{cart.itemCount}</span>
                  )}
                </NavLink>
              </li>
              {user ? (
                <>
                  <li className="nav-item">
                    <NavLink className="nav-link" to="/profile" data-testid="nav-profile">{user.firstName}</NavLink>
                  </li>
                  <li className="nav-item">
                    <button type="button" className="btn btn-link nav-link" onClick={logout}>Sign out</button>
                  </li>
                </>
              ) : (
                <>
                  <li className="nav-item"><NavLink className="nav-link" to="/login">Sign in</NavLink></li>
                  <li className="nav-item"><NavLink className="nav-link" to="/register">Register</NavLink></li>
                </>
              )}
            </ul>
          </div>
        </div>
      </nav>
      <main className="container py-4">
        <Outlet />
      </main>
      <footer className="container text-center text-muted small py-4">
        TestMart is a testing platform. No real orders or payments are processed.
      </footer>
    </>
  );
}
