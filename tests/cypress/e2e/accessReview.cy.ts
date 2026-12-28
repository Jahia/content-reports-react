import {addUserToGroup, createGroup, createSite, createUser, deleteSite, deleteUser, enableModule, grantRoles} from '@jahia/cypress';
import {checkAccessibility, openPage, openTab, PANEL, randomPassword, readDownload, REVIEW, row} from '../support/page';

const SITE = 'accessReviewSite';
const EDITOR = 'accessrevieweditor';
const GROUP = 'accessreviewgroup';
const PREFIX = 'accessreviewfiller';
const TOKEN = 'accessreviewtoken';
const PAGE_SIZE = 50;
const FILLERS = {NUMBER: String(PAGE_SIZE + 1), PREFIX};

const cleanUp = () => {
    cy.executeGroovy('deleteAccounts.groovy', FILLERS);
    deleteUser(EDITOR);
    deleteSite(SITE);
};

describe('Access review for a server administrator', () => {
    before(() => {
        // An earlier run that was stopped can leave its data
        cleanUp();
        createSite(SITE, {templateSet: 'dx-base-demo-templates', serverName: 'access-review.local', locale: 'en'});
        enableModule('content-reports-react', SITE);
        createUser(EDITOR, randomPassword());
        createGroup(GROUP, false, SITE);
        addUserToGroup(EDITOR, GROUP, SITE);
        grantRoles(`/sites/${SITE}`, ['editor'], EDITOR, 'USER');
        grantRoles(`/sites/${SITE}`, ['reviewer'], GROUP, 'GROUP');
        cy.executeGroovy('createAccounts.groovy', FILLERS);
        cy.executeGroovy('createToken.groovy', {USERNAME: EDITOR, TOKENNAME: TOKEN});
    });

    after(() => {
        cy.logout();
        cleanUp();
    });

    beforeEach(() => {
        // One session for all tests: a license can limit the number of logged-in users
        cy.loginAndStoreSession();
        openPage(SITE);
    });

    it('shows the roles of a user, direct or through a group', () => {
        cy.get(PANEL).find('input').type(EDITOR);
        cy.contains('button', 'Find').click();
        cy.contains(`${PANEL} li button`, EDITOR).click().should('have.attr', 'aria-current', 'true');

        row('editor').should('contain', `/sites/${SITE}`).and('contain', 'Direct').and('contain', 'Granted');
        row('reviewer').should('contain', `/sites/${SITE}/groups/${GROUP}`);
        checkAccessibility();
    });

    it('says when no user has the name', () => {
        cy.get(PANEL).find('input').type('nobody-has-this-name');
        cy.contains('button', 'Find').click();

        cy.contains('[role="status"]', 'No user found').should('be.visible');
    });

    it('asks for a name when the field is empty', () => {
        cy.contains('button', 'Find').click();

        cy.contains('[role="alert"]', 'Enter a user name').should('be.visible');
        cy.get(PANEL).find('input').should('have.attr', 'aria-invalid', 'true');
        checkAccessibility();
    });

    it('drops the answer of an older search', () => {
        cy.intercept('POST', '**/modules/graphql', request => {
            if (request.body.variables?.search === 'root') {
                request.alias = 'oldSearch';
                request.on('response', response => {
                    response.setDelay(2500);
                });
            }
        });
        cy.get(PANEL).find('input').type('root');
        cy.contains('button', 'Find').click();
        cy.get(PANEL).find('input').clear();
        cy.get(PANEL).find('input').type(EDITOR);
        cy.contains('button', 'Find').click();
        cy.contains(`${PANEL} li button`, EDITOR).should('be.visible');
        cy.wait('@oldSearch');

        cy.contains(`${PANEL} li button`, '/users/root').should('not.exist');
        cy.contains(`${PANEL} li button`, EDITOR).should('be.visible');
    });

    it('keeps the lines after an error, and reads again', () => {
        openTab('By role');
        row('/users/root').should('be.visible');
        // JContent sends requests of its own: break only the first one of this view
        let isBroken = false;
        cy.intercept('POST', '**/modules/graphql', request => {
            if (!isBroken && JSON.stringify(request.body).includes('ContentReportsAccessReviewRole')) {
                isBroken = true;
                request.destroy();
            }
        });
        cy.contains('button', 'Read again').click();
        cy.contains('[role="alert"]', 'The data could not be read').should('be.visible');
        row('/users/root').should('be.visible');
        checkAccessibility();
        cy.contains('button', 'Read again').click();

        cy.get('[role="alert"]').should('not.exist');
        row('/users/root').should('be.visible');
    });

    it('shows who has a role', () => {
        openTab('By role');
        cy.contains('caption', 'Full administrator').should('be.visible');
        row('/users/root').should('contain', '/groups/administrators');
        cy.get(PANEL).find('select').select('reviewer');

        cy.contains('caption', 'reviewer').should('be.visible');
        row(EDITOR).should('contain', `/sites/${SITE}/groups/${GROUP}`);
        checkAccessibility();
    });

    it('shows the API tokens and exports them without their secret', () => {
        openTab('API tokens');
        row(TOKEN).should('contain', 'Never expires').and('contain', EDITOR);
        checkAccessibility();
        cy.contains('button', 'Export').click();

        readDownload('api-tokens').then((csv: string) => {
            const lines = csv.split('\n');
            expect(lines[0]).to.equal('owner,name,state,to review,created,expires,scopes,owner locked');
            const token = lines.filter(line => line.includes(`,${TOKEN},ACTIVE,NO_EXPIRATION,`));
            expect(token).to.have.length(1);
            expect(token[0].split(',')).to.have.length(8);
        });
    });

    it('shows all accounts page by page and exports all lines', () => {
        openTab('Unused accounts');
        cy.contains(PANEL, 'Logins are recorded since').should('be.visible');
        cy.get(PANEL).find('input[type="checkbox"]').uncheck();
        cy.contains('button', 'Apply').click();
        cy.contains('[role="status"]', `Lines 1 to ${PAGE_SIZE} of`).should('be.visible');
        cy.get(`${PANEL} tbody tr`).should('have.length', PAGE_SIZE);
        checkAccessibility();
        cy.get(`${PANEL} tbody tr th`).first().invoke('text').then(first => {
            cy.contains('button', 'Next page').click();
            cy.contains('[role="status"]', `Lines ${PAGE_SIZE + 1} to`).should('be.visible');
            cy.contains(`${PANEL} tbody th`, new RegExp(`^${first}$`)).should('not.exist');
            cy.contains('button', 'Previous page').click();
            cy.contains('[role="status"]', `Lines 1 to ${PAGE_SIZE} of`).should('be.visible');
            cy.get(`${PANEL} tbody tr th`).first().should('have.text', first);
        });
        cy.contains('button', 'Previous page').should('have.attr', 'aria-disabled', 'true');
        cy.contains('button', 'Export').click();

        readDownload('accounts').then((csv: string) => {
            const fillers = csv.split('\n').filter(line => line.includes(PREFIX));
            expect(fillers).to.have.length(PAGE_SIZE + 1);
        });
    });

    it('refuses a wrong number of days and keeps the table', () => {
        openTab('API tokens');
        row(TOKEN).should('be.visible');
        cy.get(PANEL).find('input[inputmode="numeric"]').clear();
        cy.get(PANEL).find('input[inputmode="numeric"]').type('0');
        cy.contains('button', 'Apply').click();

        cy.contains('[role="alert"]', 'from 1 to 36500').should('be.visible');
        cy.get(PANEL).find('input[inputmode="numeric"]').should('have.attr', 'aria-invalid', 'true');
        row(TOKEN).should('be.visible');
        checkAccessibility();
    });

    it('moves between the tabs with the keyboard', () => {
        cy.contains('[role="tab"]', 'By user').focus();
        cy.focused().trigger('keydown', {key: 'ArrowLeft'});
        cy.focused().should('contain', 'Unused accounts').and('have.attr', 'aria-selected', 'false');
        cy.focused().click();
        cy.focused().should('contain', 'Unused accounts').and('have.attr', 'aria-selected', 'true');
        cy.focused().trigger('keydown', {key: 'ArrowLeft', altKey: true});
        cy.focused().should('contain', 'Unused accounts');
        cy.focused().trigger('keydown', {key: 'Home'});

        cy.focused().should('contain', 'By user');
        cy.get('[role="tab"][tabindex="0"]').should('have.length', 1);
    });

    it('warns when a part of the review could not be read', () => {
        cy.intercept('POST', '**/modules/graphql', request => {
            if (JSON.stringify(request.body).includes('ContentReportsAccessReviewRole')) {
                request.continue(response => {
                    const view = response.body.data.admin.contentReportsAccessReview.view;
                    view.gaps = {complete: false, unreadableEntries: 2, unreadableTokens: 0, lostLogins: 3, unreadableGroups: ['/groups/lost']};
                });
            }
        });
        openTab('By role');

        cy.contains('[role="status"]', 'This review is not complete').should('be.visible');
        cy.contains(`${PANEL} li`, 'could not be read: 2').should('be.visible');
        cy.contains(`${PANEL} li`, 'could not be recorded: 3').should('be.visible');
        cy.contains(`${PANEL} li`, '/groups/lost').should('be.visible');
        checkAccessibility();
        cy.contains('button', 'Export').click();
        readDownload('role-full-administrator', '-incomplete').should('contain', '/users/root');
    });

    it('fits a narrow window', () => {
        cy.viewport(1024, 768);
        openTab('Unused accounts');
        cy.get(PANEL).find('input[type="checkbox"]').uncheck();
        cy.contains('button', 'Apply').click();
        cy.get(`${PANEL} tbody tr`).should('have.length', PAGE_SIZE);
        cy.get(REVIEW).should($section => {
            expect($section[0].scrollWidth, 'only the table scrolls sideways').to.be.at.most($section[0].clientWidth);
        });
    });
});
