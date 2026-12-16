-- Private bucket; object names start with the villa id: {property_id}/...

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('attachments', 'attachments', false, 10485760,
        array['image/jpeg', 'image/png', 'application/pdf']);

create policy attachments_members_read on storage.objects for select to authenticated
  using (bucket_id = 'attachments'
         and (storage.foldername(name))[1] in
             (select id::text from private.my_property_ids() as id));

create policy attachments_members_insert on storage.objects for insert to authenticated
  with check (bucket_id = 'attachments'
              and (storage.foldername(name))[1] in
                  (select id::text from private.my_property_ids() as id));
