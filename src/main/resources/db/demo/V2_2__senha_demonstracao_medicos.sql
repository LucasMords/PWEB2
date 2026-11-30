-- O V2_1 deu aos oito medicos novos o hash da senha de demonstracao dos pacientes. Como ele
-- ja foi aplicado, esta migracao corrige as contas para a senha dos medicos (Medico123),
-- copiando o hash de beatriz.rocha (V1_1) em vez de repetir o literal.
update usuarios
set password = (select u.password from usuarios u where u.login = 'beatriz.rocha')
where login in ('camila.ferreira', 'rafael.costa', 'gustavo.nunes', 'larissa.monteiro',
                'felipe.andrade', 'juliana.ribeiro', 'thiago.barbosa', 'renata.carvalho');
