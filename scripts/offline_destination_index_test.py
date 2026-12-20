from build_chile_places import create, add, norm
import sqlite3
db=sqlite3.connect(":memory:");create(db)
add(db,[
 (1,-39.35,-72.5,"Gimnasio Municipal","","","","Loncoche","sports_centre","area",norm("Gimnasio Municipal")),
 (2,-38.7,-72.5,"Mall Ñielol","","","","Temuco","mall","place",norm("Mall Ñielol")),
 (3,-38.7,-72.5,"Manuel Bulnes 123","Manuel Bulnes","123","Temuco","Temuco","address","address",norm("Manuel Bulnes 123")),
 (4,-38.7,-72.5,"Manuel Bulnes 1234","Manuel Bulnes","1234","Temuco","Temuco","address","address",norm("Manuel Bulnes 1234")),
])
def find(term):
    return db.execute("SELECT d.id FROM destination_terms JOIN destinations d ON d.id=destination_terms.docid WHERE destination_terms MATCH ?",(term,)).fetchall()
assert find("gimnasio* muni* loncoche*")==[(1,)]
assert find("mall* nielol*")==[(2,)]
assert find("manuel* bulnes* 123 temuco*")==[(3,)]
assert find("mall* valdivia*")==[]
assert find("mall*")==[(2,)]
print("SQLite fixture: 5 POI/address/prefix/accent/number checks passed")
