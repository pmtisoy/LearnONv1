-- Administrative rollback for an UNUSED initial setup only. Back up real data
-- and use a forward migration instead once this schema contains application rows.
begin;
do $$
declare
    table_name text;
    has_rows boolean;
begin
    for table_name in select tablename from pg_tables where schemaname = 'learnon' loop
        execute format('select exists (select 1 from learnon.%I)', table_name) into has_rows;
        if has_rows then
            raise exception 'Refusing rollback: learnon.% contains data', table_name;
        end if;
    end loop;
end
$$;
drop schema learnon cascade;
drop role learnon_app;
commit;
