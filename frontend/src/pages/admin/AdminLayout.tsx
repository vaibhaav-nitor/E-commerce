import { NavLink, Outlet } from 'react-router-dom';

const SECTIONS = [
  { to: '/admin', label: 'Dashboard', end: true },
  { to: '/admin/products', label: 'Products', end: false },
  { to: '/admin/inventory', label: 'Inventory', end: false },
  { to: '/admin/orders', label: 'Orders', end: false },
  { to: '/admin/payments', label: 'Payments & simulation', end: false },
];

export function AdminLayout() {
  return (
    <>
      <ul className="nav nav-pills mb-3">
        {SECTIONS.map((section) => (
          <li className="nav-item" key={section.to}>
            <NavLink className="nav-link" to={section.to} end={section.end}>{section.label}</NavLink>
          </li>
        ))}
      </ul>
      <Outlet />
    </>
  );
}
