import { useEffect, useRef } from 'react';

const editors = new Set();
let approvedHash = null;
export function confirmUnsavedChanges() {
  return ![...editors].some(editor => editor.current) || window.confirm('You have unsaved changes. Leave without saving?');
}
export function guardHashNavigation(event) {
  if (approvedHash === window.location.href) { approvedHash = null; return true; }
  approvedHash = null;
  if (confirmUnsavedChanges()) return true;
  window.history.replaceState(null, '', event.oldURL);
  return false;
}

export default function useUnsavedChanges(dirty) {
  const current = useRef(dirty);
  current.current = dirty;
  useEffect(() => {
    editors.add(current);
    function unload(event) {
      if (!current.current) return;
      event.preventDefault(); event.returnValue = '';
    }
    function follow(event) {
      const link = event.target.closest?.('a[href]');
      if (!current.current || !link || event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey || link.target === '_blank' || link.hasAttribute('download') || link.href === window.location.href) return;
      if (!confirmUnsavedChanges()) { event.preventDefault(); event.stopImmediatePropagation(); return; }
      const url = new URL(link.href);
      if (url.origin === location.origin && url.pathname === location.pathname && url.search === location.search) approvedHash = url.href;
    }
    window.addEventListener('beforeunload', unload);
    document.addEventListener('click', follow, true);
    return () => { editors.delete(current); window.removeEventListener('beforeunload', unload); document.removeEventListener('click', follow, true); };
  }, []);
  return () => { current.current = false; };
}
