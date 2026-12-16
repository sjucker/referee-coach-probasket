import {ChangeDetectionStrategy, Component, ElementRef, input, OnInit, output, signal, viewChild} from '@angular/core';
import {FormControl, FormsModule, ReactiveFormsModule} from "@angular/forms";
import {MatChipGrid, MatChipInput, MatChipRemove, MatChipRow} from "@angular/material/chips";
import {MatAutocomplete, MatAutocompleteSelectedEvent, MatAutocompleteTrigger} from "@angular/material/autocomplete";
import {MatIcon} from "@angular/material/icon";
import {MatOption} from "@angular/material/select";
import {TagDTO} from "../../rest";
import {Observable} from "rxjs";
import {MatFormField, MatLabel} from "@angular/material/input";

@Component({
    selector: 'app-tag-selection',
    imports: [MatFormField, MatLabel, MatChipGrid, MatChipRow, MatChipRemove, MatIcon, FormsModule, MatAutocompleteTrigger, MatChipInput, ReactiveFormsModule, MatAutocomplete, MatOption],
    templateUrl: './tag-selection.html',
    changeDetection: ChangeDetectionStrategy.OnPush,
    styleUrl: './tag-selection.scss'
})
export class TagSelection implements OnInit {
    readonly tagInput = viewChild<ElementRef<HTMLInputElement>>('tagInput');

    readonly availableTags = input.required<Observable<TagDTO[]>>();
    private allTags: TagDTO[] = [];

    readonly initialSelectedTags = input<TagDTO[]>([]);
    readonly disabled = input(false);

    protected readonly selectedTags = signal<TagDTO[]>([]);

    readonly selected = output<TagDTO>();
    readonly removed = output<TagDTO>();

    protected readonly filteredTags = signal<TagDTO[]>([]);
    tagController = new FormControl('');

    ngOnInit(): void {
        this.availableTags().subscribe({
            next: value => {
                this.allTags = [...value];
                this.filteredTags.set([...value]);
            }
        })

        this.selectedTags.set([...this.initialSelectedTags()]);

        this.tagController.valueChanges.subscribe(value => {
            if (value && value.length > 0) {
                this.filteredTags.set(this.allTags.filter(tag => tag.name.toLowerCase().includes(value.toLowerCase())));
            } else {
                this.filteredTags.set(this.allTags.slice());
            }
        });
    }

    removeTag(tag: TagDTO) {
        this.selectedTags.update(tags => tags.filter(t => t !== tag));
        this.removed.emit(tag);
    }

    selectTag($event: MatAutocompleteSelectedEvent) {
        this.selectedTags.update(tags => [...tags, $event.option.value]);
        this.selected.emit($event.option.value);
        this.tagController.setValue(null);
        this.tagInput()!.nativeElement.value = '';
    }
}
